using System.Text.Json;
using System.Text.Json.Nodes;
using Ahaarly.Api.Catalog;
using Ahaarly.Api.Operations;
using Microsoft.AspNetCore.Http.Features;

namespace Ahaarly.Api.Admin;

internal static class CatalogMcp
{
    private const string CurrentProtocol = "2025-11-25";
    private static readonly string[] Protocols = ["2025-03-26", "2025-06-18", CurrentProtocol];
    private static readonly JsonObject ProductFields = JsonNode.Parse("""
        {
          "name":{"type":["string","null"],"maxLength":200},
          "brand":{"type":["string","null"],"maxLength":120},
          "quantity":{"type":["string","null"],"maxLength":80,"description":"Printed net quantity with unit."},
          "basis":{"type":"string","enum":["g","ml"]},
          "nutritionClassification":{"enum":["food","drink","edible_oil_fat","special_purpose",null],"description":"Explicit pack classification; never infer from basis."},
          "nutritionClassificationEvidence":{"type":["string","null"],"maxLength":300,"description":"Factual supporting evidence from the current pack or cited source; both fields or neither."},
          "nutrients":{"type":"object","additionalProperties":false,"description":"Printed values per 100 g or ml."},
          "servingSize":{"type":["string","null"],"maxLength":80},
          "ingredients":{"type":["string","null"],"maxLength":5000},
          "fssaiLicense":{"type":["string","null"],"pattern":"^[0-9]{14}$"},
          "source":{"type":"string","enum":["label_photo","web_search"]},
          "sourceUrl":{"type":["string","null"],"maxLength":2048,"description":"Required HTTPS brand or retailer page for web_search; an optional source link for label_photo."},
          "barcodeMatch":{"enum":["matched","not_seen",null]},
          "labelReader":{"enum":["ocr_rules","claude_text","claude_image",null]},
          "appVersion":{"type":["string","null"],"maxLength":40}
        }
        """)!.AsObject();
    private static readonly Dictionary<string, string[]> ToolFields = new()
    {
        ["search_products"] = ["query", "page"],
        ["get_product"] = ["barcode"],
        ["add_product"] = ProductFields.Select(pair => pair.Key).Prepend("barcode").ToArray(),
        ["update_product"] = ["barcode", "changes", "reason"],
        ["retire_product"] = ["barcode", "reason"],
        ["list_drafts"] = ["barcode", "page"],
        ["get_draft"] = ["draft_id"],
        ["update_draft"] = ["draft_id", "changes", "reason"],
        ["delete_draft"] = ["draft_id", "reason"],
        ["approve_draft"] = ["draft_id", "reason"],
    };

    internal static void MapMcp(this RouteGroupBuilder admin)
    {
        admin.MapPost("/mcp", Handle);
        admin.MapMethods("/mcp", ["GET", "DELETE"], (HttpContext http) =>
        {
            http.Response.Headers.Allow = "POST";
            return Results.StatusCode(405);
        });
    }

    private static async Task<IResult> Handle(HttpContext http, ProductCatalog catalog, CancellationToken ct)
    {
        var version = http.Request.Headers["MCP-Protocol-Version"];
        if (version.Count > 1 || version.Count == 1 && !Protocols.Contains(version[0]))
            return Results.BadRequest();
        if (!http.Request.HasJsonContentType())
            return Results.StatusCode(415);
        if (http.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } limit)
            limit.MaxRequestBodySize = 32 * 1024;

        JsonDocument document;
        try
        {
            document = await JsonDocument.ParseAsync(http.Request.Body, new JsonDocumentOptions { MaxDepth = 24 }, ct);
        }
        catch (BadHttpRequestException bad) when (bad.StatusCode == StatusCodes.Status413PayloadTooLarge)
        {
            return Results.StatusCode(StatusCodes.Status413PayloadTooLarge);
        }
        catch (JsonException)
        {
            return RpcError(null, -32700, "Invalid JSON");
        }

        using (document)
        {
            var request = document.RootElement;
            if (request.ValueKind != JsonValueKind.Object || Text(request, "jsonrpc") != "2.0" ||
                Text(request, "method") is not { } method)
                return RpcError(null, -32600, "Invalid request");

            var id = Property(request, "id");
            if (id.ValueKind == JsonValueKind.Undefined)
                return Results.StatusCode(202);
            if (id.ValueKind is not (JsonValueKind.String or JsonValueKind.Number))
                return RpcError(null, -32600, "Invalid request ID");

            var args = Property(request, "params");
            switch (method)
            {
                case "initialize":
                    var requested = Text(args, "protocolVersion");
                    if (requested is null)
                        return RpcError(id, -32602, "A protocol version is required");
                    return Reply(id, new
                    {
                        protocolVersion = Protocols.Contains(requested) ? requested : CurrentProtocol,
                        capabilities = new { tools = new { } },
                        serverInfo = new { name = "ahaarly-food-catalog", version = "1.0.0" },
                        instructions = "Use a photo of the actual pack or a cited brand or retailer page. " +
                            "Send label values per 100 g or ml. Changes are queued for operator review; approve your own drafts only in the review screen.",
                    });
                case "ping":
                    return Reply(id, new { });
                case "tools/list":
                    return Reply(id, new { tools = Tools() });
                case "tools/call":
                    var name = Text(args, "name");
                    if (name is null || !ToolFields.TryGetValue(name, out var fields))
                    {
                        await catalog.LogToolAsync("unknown_tool", null, "invalid_tool", ct);
                        return RpcError(id, -32602, "Unknown tool");
                    }
                    var result = await Call(name, fields, Property(args, "arguments"), catalog, AdminAccess.Actor(http), ct);
                    return Reply(id, new
                    {
                        content = new[] { new { type = "text", text = ProductRules.Encode(result.Data) } },
                        structuredContent = result.Data,
                        isError = result.Error,
                    });
                default:
                    return RpcError(id, -32601, "Method not found");
            }
        }
    }

    private static async Task<(object Data, bool Error)> Call(string name, string[] fields, JsonElement input,
        ProductCatalog catalog, string actor, CancellationToken ct)
    {
        string? barcode = null;
        var errors = new Dictionary<string, string>();
        var outcome = "ok";
        var audit = true;
        try
        {
            if (input.ValueKind == JsonValueKind.Undefined && name is "search_products" or "list_drafts")
                input = JsonSerializer.SerializeToElement(new { });
            if (input.ValueKind != JsonValueKind.Object)
            {
                errors["arguments"] = "Supply a JSON object.";
                return Error();
            }
            CheckProperties(input, fields, errors);
            if (name is "search_products" or "list_drafts")
            {
                var query = Text(input, "query");
                if (Property(input, "query").ValueKind != JsonValueKind.Undefined &&
                    (query is null || query.Length > 200))
                    errors["query"] = "Use a search string of at most 200 characters.";
                var page = 1;
                var number = Property(input, "page");
                if (number.ValueKind != JsonValueKind.Undefined &&
                    (number.ValueKind != JsonValueKind.Number || !number.TryGetInt32(out page) || page is < 1 or > 100_000))
                    errors["page"] = "Use a page number from 1 to 100000.";
                if (name == "list_drafts")
                {
                    if (Property(input, "barcode").ValueKind != JsonValueKind.Undefined)
                    {
                        barcode = new ProductLookupRequest(Text(input, "barcode") ?? "").CanonicalBarcode();
                        if (barcode is null)
                            errors["barcode"] = "Enter a valid GTIN including its check digit.";
                    }
                    return errors.Count > 0 ? Error() : (await catalog.ListDraftsAsync(barcode, page, ct), false);
                }

                return errors.Count > 0 ? Error() : (await catalog.SearchAsync(query, page, false, ct), false);
            }

            if (name is "get_draft" or "update_draft" or "delete_draft" or "approve_draft")
            {
                if (!Guid.TryParse(Text(input, "draft_id"), out var id))
                    errors["draft_id"] = "Supply the ID from list_drafts.";
                var draftReason = name == "get_draft" ? null : ProductRules.Reason(Text(input, "reason"));
                if (draftReason is null && (name is "update_draft" or "delete_draft" ||
                    name == "approve_draft" && Property(input, "reason").ValueKind != JsonValueKind.Undefined))
                    errors["reason"] = "Enter a reason of 1 to 300 characters.";
                if (errors.Count != 0)
                    return Error();

                var pending = await catalog.FindDraftAsync(id, ct);
                if (pending is null)
                {
                    outcome = "not_found";
                    return (new { error = outcome, message = "No pending draft with that ID." }, true);
                }

                barcode = pending.Barcode;
                if (name == "get_draft")
                    return (PendingDraft.Read(pending), false);
                if (name == "approve_draft")
                {
                    // ADM-1: an MCP identity must never publish its own proposal; a person approves it in the review screen.
                    if (string.Equals(pending.Channel, "via_mcp", StringComparison.Ordinal) &&
                        string.Equals(pending.Operator, actor, StringComparison.OrdinalIgnoreCase))
                    {
                        outcome = "self_approval_blocked";
                        return (new { error = outcome, message = "A draft you proposed must be approved by an operator in the review screen." }, true);
                    }

                    var published = await catalog.ApproveDraftAsync(barcode, id, null, draftReason, actor, "via_mcp", ct);
                    outcome = "published";
                    return (new { status = outcome, draftId = id, published }, false);
                }
                if (name == "delete_draft")
                {
                    await catalog.DeleteDraftAsync(barcode, id, draftReason!, actor, "via_mcp", ct);
                    outcome = "deleted";
                    return (new { status = outcome, draftId = id, barcode }, false);
                }

                var revised = Merge(barcode, Property(input, "changes"), ProductRules.Read(pending.Document), errors);
                if (errors.Count != 0)
                    return Error();
                var replacement = await catalog.ReviseDraftAsync(barcode, id, revised!, draftReason!, actor, "via_mcp", ct);
                outcome = "queued_for_review";
                return (new { status = outcome, draftId = replacement, barcode }, false);
            }

            barcode = new ProductLookupRequest(Text(input, "barcode")?.Trim() ?? "").CanonicalBarcode();
            if (barcode is null)
                errors["barcode"] = "Enter a valid GTIN including its check digit.";
            var requiresReason = name is "update_product" or "retire_product";
            var reason = requiresReason ? ProductRules.Reason(Text(input, "reason")) : null;
            if (requiresReason && reason is null)
                errors["reason"] = "Enter a reason of 1 to 300 characters.";
            if (errors.Count != 0)
                return Error();

            var current = name == "add_product" ? null : await catalog.GetAsync(barcode!, ct);
            if (name != "add_product" && current is null)
            {
                outcome = "not_found";
                return (new { error = outcome, message = "No product matches this barcode." }, true);
            }
            if (name == "get_product")
                return (new { current!.Product, current.Version, current.UpdatedAt, current.Retired,
                    insights = LabelInsights.ForProduct(current), nutritionInsights = LabelInsightsV2.ForProduct(current) }, false);

            var action = name switch
            {
                "add_product" => "add",
                "update_product" => "update",
                _ => "retire",
            };
            var candidate = action == "retire" ? current!.Product :
                Merge(barcode!, action == "add" ? input : Property(input, "changes"), current?.Product, errors);
            if (errors.Count != 0)
                return Error();
            var draft = await catalog.ProposeAsync(new(action, candidate!, current?.Version ?? 0, reason), actor, name, ct);
            outcome = "queued_for_review";
            return (new { status = outcome, draftId = draft, barcode }, false);
        }
        catch (CatalogConflict conflict)
        {
            outcome = "conflict";
            return (new { error = outcome, message = conflict.Message }, true);
        }
        catch
        {
            audit = false;
            throw;
        }
        finally
        {
            if (audit && outcome is not ("queued_for_review" or "deleted" or "published"))
                await catalog.LogToolAsync(name, barcode, errors.Count != 0 ? "invalid_fields" : outcome, ct);
        }

        (object, bool) Error() => (new { fields = errors }, true);
    }

    private static ProductData? Merge(string barcode, JsonElement changes, ProductData? current,
        Dictionary<string, string> errors)
    {
        if (changes.ValueKind != JsonValueKind.Object || !changes.EnumerateObject().Any())
        {
            errors["changes"] = "Supply at least one product field to change.";
            return null;
        }
        var merged = current is null ? new JsonObject() :
            JsonSerializer.SerializeToNode(current, ProductRules.Json)!.AsObject();
        if (current is not null)
            CheckProperties(changes, ProductFields.Select(pair => pair.Key), errors);
        foreach (var field in changes.EnumerateObject())
        {
            if (!ProductFields.ContainsKey(field.Name))
                continue;
            if (field.Name == "nutrients")
            {
                if (field.Value.ValueKind != JsonValueKind.Object)
                {
                    errors["nutrients"] = "Supply an object keyed by nutrient.";
                    continue;
                }
                var nutrients = merged["nutrients"]?.AsObject() ?? new JsonObject();
                CheckProperties(field.Value, ProductRules.Nutrients.Select(definition => definition.Key), errors);
                foreach (var nutrient in field.Value.EnumerateObject())
                {
                    if (ProductRules.Nutrients.All(definition => definition.Key != nutrient.Name))
                        continue;
                    if (nutrient.Value.ValueKind == JsonValueKind.Null && current is not null)
                        nutrients.Remove(nutrient.Name);
                    else if (nutrient.Value.ValueKind != JsonValueKind.Number || !nutrient.Value.TryGetDecimal(out var amount))
                        errors[nutrient.Name] = "Supply a numeric value per 100 units.";
                    else
                        nutrients[nutrient.Name] = amount;
                }
                merged["nutrients"] = nutrients;
            }
            else if (field.Value.ValueKind is not (JsonValueKind.String or JsonValueKind.Null))
                errors[field.Name] = "Supply text or null.";
            else
                merged[field.Name] = field.Value.GetString();
        }
        merged["barcode"] = barcode;
        var validation = new Dictionary<string, string>();
        var product = ProductRules.Validate(merged.Deserialize<ProductData>(ProductRules.Json)!, validation);
        foreach (var error in validation)
            errors.TryAdd(error.Key, error.Value);
        return product;
    }

    private static void CheckProperties(JsonElement value, IEnumerable<string> keys, Dictionary<string, string> errors)
    {
        var allowed = keys.ToHashSet();
        var seen = new HashSet<string>();
        if (value.EnumerateObject().Any(field => !allowed.Contains(field.Name) || !seen.Add(field.Name)))
            errors["arguments"] = "Use only the fields in the tool schema, once each.";
    }

    private static object[] Tools()
    {
        var add = ProductFields.DeepClone().AsObject();
        var changes = ProductFields.DeepClone().AsObject();
        var nutrientProperties = new JsonObject();
        var changedNutrients = new JsonObject();
        var required = new JsonArray();
        foreach (var nutrient in ProductRules.Nutrients)
        {
            nutrientProperties[nutrient.Key] = new JsonObject
            {
                ["type"] = "number", ["minimum"] = 0, ["maximum"] = nutrient.Max,
                ["description"] = $"{nutrient.Label}, in {nutrient.Symbol}.",
            };
            var changed = nutrientProperties[nutrient.Key]!.DeepClone();
            if (!nutrient.Required)
                changed["type"] = new JsonArray("number", "null");
            changedNutrients[nutrient.Key] = changed;
            if (nutrient.Required)
                required.Add(nutrient.Key);
        }
        add["nutrients"]!["properties"] = nutrientProperties;
        add["nutrients"]!["required"] = required;
        changes["nutrients"]!["properties"] = changedNutrients;
        add["name"]!["type"] = "string";
        add["barcode"] = BarcodeSchema();
        return
        [
            Tool("search_products", "Search active products by barcode, product, or brand. Returns up to 50 entries.",
                new JsonObject
                {
                    ["query"] = new JsonObject { ["type"] = "string", ["maxLength"] = 200 },
                    ["page"] = new JsonObject { ["type"] = "integer", ["minimum"] = 1, ["maximum"] = 100_000, ["default"] = 1 },
                }),
            Tool("get_product", "Read the current catalog version for a barcode.",
                new JsonObject { ["barcode"] = BarcodeSchema() }, "barcode"),
            Tool("add_product", "Queue a new product. Use a photo of the physical pack or cite a brand or retailer page.",
                add, "barcode", "name", "basis", "nutrients", "source"),
            Tool("update_product", "Queue a correction. Omitted fields and nutrient keys are preserved.",
                new JsonObject
                {
                    ["barcode"] = BarcodeSchema(), ["changes"] = Schema(changes), ["reason"] = ReasonSchema(),
                }, "barcode", "changes", "reason"),
            Tool("retire_product", "Queue a retirement. The product remains available until approved.",
                new JsonObject { ["barcode"] = BarcodeSchema(), ["reason"] = ReasonSchema() }, "barcode", "reason"),
            Tool("list_drafts", "List pending drafts, optionally for a barcode. Returns up to 50 per page.",
                new JsonObject
                {
                    ["barcode"] = BarcodeSchema(),
                    ["page"] = new JsonObject { ["type"] = "integer", ["minimum"] = 1, ["maximum"] = 100_000 },
                }),
            Tool("get_draft", "Read a pending draft. Drafts are visible to catalog operators.",
                new JsonObject { ["draft_id"] = DraftIdSchema() }, "draft_id"),
            Tool("update_draft", "Revise a pending draft and return its new ID. Omitted fields are preserved.",
                new JsonObject
                {
                    ["draft_id"] = DraftIdSchema(), ["changes"] = Schema(changes.DeepClone().AsObject()),
                    ["reason"] = ReasonSchema(),
                }, "draft_id", "changes", "reason"),
            Tool("delete_draft", "Withdraw your pending MCP draft from review.",
                new JsonObject { ["draft_id"] = DraftIdSchema(), ["reason"] = ReasonSchema() }, "draft_id", "reason"),
            Tool("approve_draft", "Publish the exact pending draft revision reviewed by the operator. Drafts you proposed yourself cannot be approved here; use the review screen. Call update_draft first if corrections are needed.",
                new JsonObject { ["draft_id"] = DraftIdSchema(), ["reason"] = ReasonSchema() }, "draft_id"),
        ];
    }

    private static JsonObject BarcodeSchema() => new() { ["type"] = "string", ["pattern"] = "^[0-9]{8,14}$" };
    private static JsonObject DraftIdSchema() => new() { ["type"] = "string", ["format"] = "uuid" };
    private static JsonObject ReasonSchema() => new() { ["type"] = "string", ["minLength"] = 1, ["maxLength"] = 300 };
    private static JsonObject Schema(JsonObject properties, params string[] required) => new()
    {
        ["type"] = "object", ["additionalProperties"] = false, ["properties"] = properties,
        ["required"] = new JsonArray(required.Select(field => (JsonNode?)JsonValue.Create(field)).ToArray()),
    };
    private static object Tool(string name, string description, JsonObject properties, params string[] required) =>
        new { name, description, inputSchema = Schema(properties, required) };

    private static JsonElement Property(JsonElement value, string name) =>
        value.ValueKind == JsonValueKind.Object && value.TryGetProperty(name, out var field) ? field : default;
    private static string? Text(JsonElement value, string name) =>
        Property(value, name) is { ValueKind: JsonValueKind.String } field ? field.GetString() : null;
    private static IResult Reply(JsonElement id, object data) => Results.Json(new { jsonrpc = "2.0", id = id.Clone(), result = data });
    private static IResult RpcError(JsonElement? id, int code, string message) => Results.Json(
        new { jsonrpc = "2.0", id = id?.Clone(), error = new { code, message } }, new JsonSerializerOptions());
}
