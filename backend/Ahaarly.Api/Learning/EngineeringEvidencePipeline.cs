using Ahaarly.Api.Catalog;
using Microsoft.AspNetCore.Http;
using Microsoft.EntityFrameworkCore;
using System.Text.Json;

namespace Ahaarly.Api.Learning;

// The source is an isolated, trusted adapter contract, not an HTTP input. It must
// emit one canonical deduplicated cohort for this exact scope and completed UTC day.
// No event/user identifiers, raw events, arbitrary intervals or free text cross it.
internal readonly record struct EngineeringCohortKey(LearningSkill Skill, EngineeringDefectCode Code,
    LearningBaseVersion BaseVersion, DateOnly UtcDay);
internal readonly record struct EngineeringDailyAggregate(EngineeringCohortKey Key, int Samples, int Failures);
internal interface IEngineeringDailyAggregateSource
{
    Task<EngineeringDailyAggregate?> ReadAsync(EngineeringCohortKey key, CancellationToken ct);
}
internal readonly record struct EngineeringIntakeResult(Guid? CandidateId, EvidenceAppendStatus Status);

internal sealed class EngineeringEvidencePipeline(LearningDraftDb db, IEngineeringDailyAggregateSource source)
{
    internal async Task<EngineeringIntakeResult> ImportAsync(EngineeringCohortKey key, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        var today = DateOnly.FromDateTime(db.Now().UtcDateTime);
        if (key.UtcDay >= today || key.UtcDay < today.AddDays(-LearningEvidenceStore.LookbackDays) ||
            !key.BaseVersion.Valid || !Enum.IsDefined(key.Skill) || !Enum.IsDefined(key.Code))
            return new(null, EvidenceAppendStatus.Invalid);
        var aggregate = await source.ReadAsync(key, ct);
        ct.ThrowIfCancellationRequested();
        if (aggregate is not { } row || row.Key != key) return new(null, EvidenceAppendStatus.Invalid);
        LearningCandidate candidate;
        try
        {
            candidate = LearningCandidate.Create(key.Skill, LearningTrigger.SuspectedDefect, key.BaseVersion,
                LearningEvidence.Aggregate(row.Samples, row.Failures), key.Code);
        }
        catch (ArgumentException) { return new(null, EvidenceAppendStatus.Invalid); }

        if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Intake requires a clean context.");
        db.ChangeTracker.Clear();
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        try
        {
            var receipt = await new LearningDraftStore(db).SubmitAsync(candidate, ct);
            var status = await new LearningEvidenceStore(db).AppendAsync(receipt.CandidateId, candidate.Fingerprint,
                key.UtcDay, row.Samples, row.Failures, ct);
            if (status is EvidenceAppendStatus.Added or EvidenceAppendStatus.Duplicate or EvidenceAppendStatus.Conflict)
            {
                await transaction.CommitAsync(ct);
                return new(receipt.CandidateId, status);
            }
            return new(null, status);
        }
        finally { db.ChangeTracker.Clear(); }
    }
}

internal enum EngineeringProbeStatus
{
    NotRun, Unsupported, NotReproduced, Reproduced, Inconclusive, Invalid, Closed, Retry
}

internal sealed class EngineeringReproductionRow : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public Guid CandidateId { get; private set; }
    public string Fingerprint { get; private set; } = "";
    public int FixtureVersion { get; private set; }
    public EngineeringDefectCode Code { get; private set; }
    public EngineeringProbeStatus Result { get; private set; }
    private EngineeringReproductionRow() { }
    internal EngineeringReproductionRow(LearningDraftRow candidate, EngineeringProbeStatus result,
        int fixtureVersion = EngineeringReproductionStore.FixtureVersion)
        => (CandidateId, Fingerprint, FixtureVersion, Code, Result) =
            (candidate.Id, candidate.Fingerprint, fixtureVersion,
                candidate.DefectCode!.Value, result);
}

internal readonly record struct EngineeringProbeObservation(EngineeringProbeStatus Status,
    DateTimeOffset? RecordedAt = null, int? FixtureVersion = null);

// RSI-06/11: explicit offline probes only. Version 2 executes the actual
// ASP.NET Core result into a synthetic HTTP response. Android tool-schema and
// persistence failures remain unsupported by this .NET receipt boundary.
internal sealed class EngineeringReproductionStore(LearningDraftDb db)
{
    internal const int FixtureVersion = 2;
    internal const int RouteFixtureVersion = 3;
    internal static bool Supports(EngineeringDefectCode code) =>
        code == EngineeringDefectCode.BackendResponseContractMismatch;

    internal static bool MatchesCatalogFailure(IResult result, int status, string error)
    {
        if (result is not IStatusCodeHttpResult actual || actual.StatusCode != status ||
            result is not IValueHttpResult value || value.Value is null) return false;
        var json = JsonSerializer.SerializeToElement(value.Value, ProductRules.Json);
        return json.ValueKind == JsonValueKind.Object && json.EnumerateObject().Count() == 1 &&
            json.TryGetProperty("error", out var field) && field.ValueKind == JsonValueKind.String &&
            field.GetString() == error;
    }

    // Exercise the same IResult execution/serialization as ASP.NET Core, with
    // framework-only services and no application host, credentials or database.
    internal static async Task<bool> MatchesCatalogResponseAsync(IResult result, int status,
        string error, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        using var services = new ServiceCollection().AddLogging().AddOptions().BuildServiceProvider();
        using var body = new MemoryStream();
        var http = new DefaultHttpContext { RequestServices = services, RequestAborted = ct };
        http.Response.Body = body;
        await result.ExecuteAsync(http);
        ct.ThrowIfCancellationRequested();
        if (http.Response.StatusCode != status ||
            !string.Equals(http.Response.ContentType?.Split(';')[0].Trim(), "application/json",
                StringComparison.OrdinalIgnoreCase) || body.Length is 0 or > 4096)
            return false;
        body.Position = 0;
        try
        {
            using var json = await JsonDocument.ParseAsync(body, cancellationToken: ct);
            var root = json.RootElement;
            return root.ValueKind == JsonValueKind.Object && root.EnumerateObject().Count() == 1 &&
                root.TryGetProperty("error", out var field) && field.ValueKind == JsonValueKind.String &&
                field.GetString() == error;
        }
        catch (JsonException) { return false; }
    }

    internal static async Task<EngineeringProbeStatus> ExecuteAsync(
        Func<int, IResult> response, CancellationToken ct)
    {
        try
        {
            // Frozen expectations are independent of the endpoint result constructors.
            foreach (var (status, error) in new[] { (400, "invalid_barcode"),
                (404, "product_not_found"), (503, "product_lookup_unavailable") })
            {
                ct.ThrowIfCancellationRequested();
                if (!await MatchesCatalogResponseAsync(response(status), status, error, ct))
                    return EngineeringProbeStatus.Reproduced;
            }
            return EngineeringProbeStatus.NotReproduced;
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception) { return EngineeringProbeStatus.Inconclusive; }
    }

    // Trusted isolated harness only: the caller owns the authenticated test host and
    // fault injection. No HTTP request, external receipt or production adapter can invoke this.
    internal static async Task<EngineeringProbeStatus> ExecuteRouteAsync(
        Func<int, CancellationToken, Task<HttpResponseMessage>> send, CancellationToken ct)
    {
        try
        {
            foreach (var (status, error) in new[] { (400, "invalid_barcode"),
                (404, "product_not_found"), (503, "product_lookup_unavailable") })
            {
                ct.ThrowIfCancellationRequested();
                using var response = await send(status, ct);
                ct.ThrowIfCancellationRequested();
                if ((int)response.StatusCode != status || response.Headers.CacheControl?.NoStore != true ||
                    response.Content.Headers.ContentType?.MediaType != "application/json")
                    return EngineeringProbeStatus.Reproduced;
                await using var body = await response.Content.ReadAsStreamAsync(ct);
                var buffer = new byte[4097];
                var count = await body.ReadAtLeastAsync(buffer, buffer.Length, throwOnEndOfStream: false, cancellationToken: ct);
                if (count is 0 or > 4096) return EngineeringProbeStatus.Reproduced;
                try
                {
                    using var json = JsonDocument.Parse(buffer.AsMemory(0, count));
                    var root = json.RootElement;
                    if (root.ValueKind != JsonValueKind.Object || root.EnumerateObject().Count() != 1 ||
                        !root.TryGetProperty("error", out var field) || field.ValueKind != JsonValueKind.String ||
                        field.GetString() != error) return EngineeringProbeStatus.Reproduced;
                }
                catch (JsonException) { return EngineeringProbeStatus.Reproduced; }
            }
            return EngineeringProbeStatus.NotReproduced;
        }
        catch (OperationCanceledException) { throw; }
        catch (Exception) { return EngineeringProbeStatus.Inconclusive; }
    }

    private static bool Recorded(EngineeringProbeStatus result) => result is
        EngineeringProbeStatus.NotReproduced or EngineeringProbeStatus.Reproduced or EngineeringProbeStatus.Inconclusive;

    internal async Task<EngineeringProbeObservation> ObserveAsync(LearningDraftRow draft, CancellationToken ct, int? fixtureVersion = null)
    {
        if (LearningEvidenceProvenance.ReconstructDraft(draft)?.DefectCode is not { } code)
            return new(EngineeringProbeStatus.Invalid);
        if (!Supports(code)) return new(EngineeringProbeStatus.Unsupported);
        var rows = db.EngineeringReproductions.AsNoTracking().Where(x => x.CandidateId == draft.Id);
        rows = fixtureVersion is { } version ? rows.Where(x => x.FixtureVersion == version) :
            rows.Where(x => x.FixtureVersion == FixtureVersion || x.FixtureVersion == RouteFixtureVersion);
        var row = await rows.OrderByDescending(x => x.FixtureVersion).FirstOrDefaultAsync(ct);
        if (row is null) return new(EngineeringProbeStatus.NotRun);
        return row.Fingerprint == draft.Fingerprint && row.Code == code && Recorded(row.Result) &&
            row.CreatedAt >= draft.CreatedAt && row.CreatedAt <= db.Now()
            ? new(row.Result, row.CreatedAt, row.FixtureVersion) : new(EngineeringProbeStatus.Invalid);
    }

    internal Task<EngineeringProbeObservation> RunAsync(Guid id, string fingerprint, CancellationToken ct = default)
        => RunFixtureAsync(id, fingerprint, FixtureVersion, token => ExecuteAsync(ProductLookupEndpoint.LookupFailure, token), ct);

    internal Task<EngineeringProbeObservation> RunRouteAsync(Guid id, string fingerprint,
        Func<int, CancellationToken, Task<HttpResponseMessage>> send, CancellationToken ct = default)
        => RunFixtureAsync(id, fingerprint, RouteFixtureVersion, token => ExecuteRouteAsync(send, token), ct);

    private async Task<EngineeringProbeObservation> RunFixtureAsync(Guid id, string fingerprint, int fixtureVersion,
        Func<CancellationToken, Task<EngineeringProbeStatus>> execute, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Probe requires a clean context.");
        db.ChangeTracker.Clear();
        try
        {
            // Explicit isolated execution only, and honor the persistent pause/kill fence.
            if (await new LearningWorkerControlStore(db).FenceAsync(LearningWorkerMode.Enabled, false, ct) is null)
                return new(EngineeringProbeStatus.Closed);
            var draft = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == id, ct);
            if (draft is null || draft.Fingerprint != fingerprint ||
                LearningEvidenceProvenance.ReconstructDraft(draft)?.DefectCode is not { } code)
                return new(EngineeringProbeStatus.Invalid);
            if (await db.ReviewDecisions.AnyAsync(x => x.CandidateId == id, ct) ||
                await new LearningEvidenceStore(db).HasConflictAsync(id, ct))
                return new(EngineeringProbeStatus.Closed);
            var previous = await ObserveAsync(draft, ct, fixtureVersion);
            if (previous.Status != EngineeringProbeStatus.NotRun) return previous;
            ct.ThrowIfCancellationRequested();
            var result = await execute(ct);
            ct.ThrowIfCancellationRequested();
            var row = new EngineeringReproductionRow(draft, result, fixtureVersion);
            db.EngineeringReproductions.Add(row);
            db.Audit.Add(LearningDraftAuditRow.EngineeringProbe(id));
            await db.SaveChangesAsync(ct);
            return new(result, row.CreatedAt, fixtureVersion);
        }
        catch (DbUpdateConcurrencyException) { return new(EngineeringProbeStatus.Retry); }
        catch (DbUpdateException) { return new(EngineeringProbeStatus.Retry); }
        finally { db.ChangeTracker.Clear(); }
    }
}
