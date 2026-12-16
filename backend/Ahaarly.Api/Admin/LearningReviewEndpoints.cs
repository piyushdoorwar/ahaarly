using System.Text.Json;
using Ahaarly.Api.Learning;
using Ahaarly.Api.Operations;
using Microsoft.Extensions.DependencyInjection;

namespace Ahaarly.Api.Admin;

internal static class LearningReviewEndpoints
{
    internal static void MapLearningReview(this RouteGroupBuilder admin)
    {
        // The parent /admin group supplies Access authentication, operator
        // allowlist, private headers and mandatory same-origin POST checks.
        // No learning context is registered by production startup.
        admin.MapGet("/learning", async (HttpContext http, CancellationToken ct) =>
        {
            var db = http.RequestServices.GetService<LearningDraftDb>();
            if (db is null || !await LearningReviewerConnection.CanReviewAsync(db, ct)) return AdminViews.LearningUnavailable();
            var page = Page(http);
            var monitoring = new LearningMonitoringStore(db);
            return AdminViews.LearningQueue(await new LearningReviewStore(db).QueueAsync(page, ct), page,
                await monitoring.RecentAsync(ct), await monitoring.RestrictionAsync(ct));
        });
        admin.MapGet("/learning/{id:guid}", async (Guid id, HttpContext http, CancellationToken ct) =>
        {
            var db = http.RequestServices.GetService<LearningDraftDb>();
            if (db is null || !await LearningReviewerConnection.CanReviewAsync(db, ct)) return AdminViews.LearningUnavailable();
            var store = new LearningReviewStore(db);
            var item = await store.DetailAsync(id, ct);
            var page = Page(http);
            return item is null ? AdminViews.Problem("Learning candidate not found.", 404) :
                AdminViews.LearningDetail(item, await store.HistoryAsync(id, page, ct), page);
        });
        admin.MapPost("/learning/{id:guid}", async (Guid id, HttpContext http, CancellationToken ct) =>
        {
            var db = http.RequestServices.GetService<LearningDraftDb>();
            if (db is null || !await LearningReviewerConnection.CanReviewAsync(db, ct))
                return AdminViews.Problem("Learning storage is not enabled or reviewer privileges are unsuitable.", 503);
            if (!http.Request.HasFormContentType) return AdminViews.Problem("Use the review form.", 400);
            var form = await AdminForm.Read(http, ct);
            // Explicitly reject approval even if an offline evaluation passed.
            if (form.Get("action") == "approve")
                return AdminViews.Problem("Approval is blocked until trusted production-quality evaluation is available.", 409);
            var action = form.Get("action") switch
            {
                "request-changes" => LearningReviewAction.RequestChanges,
                "reject" => LearningReviewAction.Reject,
                _ => (LearningReviewAction)0
            };
            var reasonText = form.Get("reason");
            if (!Enum.TryParse<LearningReviewReason>(reasonText, out var reason) ||
                reason.ToString() != reasonText || !Enum.IsDefined(reason) ||
                !Enum.IsDefined(action) || form.Get("confirm") != "yes" || form.Version < 1 ||
                form.Get("fingerprint") is not { Length: 64 } fingerprint)
                return AdminViews.Problem("Choose a decision and reason, and confirm the review.", 400);
            Guid? evaluationId = null;
            if (form.Get("evaluation") is not { } raw)
                return AdminViews.Problem("Review the current evaluation first.", 400);
            if (raw.Length != 0)
            {
                if (!Guid.TryParse(raw, out var parsed)) return AdminViews.Problem("Invalid evaluation reference.", 400);
                evaluationId = parsed;
            }
            var saved = await new LearningReviewStore(db).RecordAsync(id, fingerprint, form.Version,
                evaluationId, AdminAccess.Actor(http), action, reason, ct);
            return saved ? AdminViews.RedirectNotice("/admin/learning", "learning-reviewed") :
                AdminViews.Problem("The review changed or was already recorded. Open the latest candidate.", 409);
        });
    }

    private static int Page(HttpContext http) =>
        int.TryParse(http.Request.Query["page"], out var page) && page is >= 1 and <= 100000 ? page : 1;
}

internal static partial class AdminViews
{
    internal static IResult LearningUnavailable() => Page("AI learning", $"""
        <section class="panel operations-card learning-state"><header class="operations-card-heading"><h2>Learning unavailable</h2>{Badge("neutral", "block", "Not configured")}</header>
        <p>Learning storage is not configured. No worker, candidate approval or runtime activation is enabled.</p>
        <p>This console does not enable learning. No operator action is available here.</p></section>
        """);

    internal static IResult LearningQueue(LearningReviewItem[] items, int page,
        LearningMonitoringRow[]? monitoring = null, LearningWorkerRestriction? restriction = null)
    {
        var rows = string.Join("", items.Take(50).Select(item => $"""
            <tr><td class="learning-skill"><a href="/admin/learning/{item.Candidate.Id}">{H(item.Candidate.Skill.ToString())}</a></td>
            <td>{H(item.Candidate.Trigger.ToString())}</td><td>{H(item.Candidate.Risk.ToString())}</td>
            <td class="learning-status">{H(LearningStatus(item))}</td></tr>
            """));
        return Page("AI learning", $"""
            <section class="panel operations-card learning-state"><header class="operations-card-heading"><h2>Review-only learning</h2>{Badge("neutral", "block", "Inactive proposals")}</header><p>All proposals remain inactive. Offline evidence is not approval or deployment.</p></section>
            <section class="operations-summary"><h2>Candidate queue</h2><p>{Math.Min(50, items.Length)} candidate(s) on this page.</p></section>
            {(items.Length == 0 ? Notice("No learning candidates.", "empty") : $"""
            <div class="scroll"><table class="learning-table">
            <thead><tr><th scope="col">Skill</th><th scope="col">Trigger</th><th scope="col">Risk</th><th scope="col">Review status</th></tr></thead>
            <tbody>{rows}</tbody></table></div>
            """)}
            {Pagination(page, items.Length > 50, "/admin/learning")}
            {LearningMonitoringPanel(monitoring ?? [], restriction)}
            """);
    }

    private static string LearningMonitoringPanel(LearningMonitoringRow[] records, LearningWorkerRestriction? restriction)
    {
        var state = restriction switch
        {
            LearningWorkerRestriction.None => "No persistent restriction (not an enablement signal)",
            LearningWorkerRestriction.Paused => "Paused",
            LearningWorkerRestriction.Killed => "Killed",
            _ => "Unknown; fail closed"
        };
        var rows = string.Join("", records.Select(row => $"""
            <tr><td>{Date(row.CreatedAt)}</td><td>{H(row.Skill.ToString())}</td>
            <td>{row.BaselineTasks} / {row.CurrentTasks}</td>
            <td>{H(row.Block?.ToString() ?? "No block detected")}</td>
            <td>{H(row.After.ToString())}</td><td>{H(LearningMonitoringGuidance.For(row.Block))}</td></tr>
            """));
        return $"""
            <section class="panel operations-card"><h2>Regression monitoring</h2>
            <p>Persistent worker restriction: <strong>{H(state)}</strong></p>
            <p>Isolated aggregate checks only. No live monitor, automatic resume, deployment or rollback is enabled.</p>
            {(records.Length == 0 ? "<p>No monitoring records yet.</p>" : $"""
            <div class="scroll learning-evidence-scroll"><table><thead><tr><th>Recorded</th><th>Skill</th>
            <th>Baseline / current tasks</th><th>Decision</th><th>Recorded restriction</th><th>Operator guidance</th>
            </tr></thead><tbody>{rows}</tbody></table></div>
            """)}
            </section>
            """;
    }

    private static string LearningStatus(LearningReviewItem item) => item.Lifecycle switch
        {
            LearningLifecycle.Rejected => "Rejected · inactive",
            LearningLifecycle.ChangesRequested => "Changes requested · inactive",
            LearningLifecycle.Evaluating => "Evaluating · inactive",
            LearningLifecycle.AwaitingTrustedEvaluation => "Offline evaluation passed · awaiting trusted evidence · inactive",
            LearningLifecycle.EvaluationBlocked => "Evaluation blocked",
            LearningLifecycle.StaleEvidence => "Evaluation provenance invalid or stale · inactive",
            LearningLifecycle.EngineeringInvestigation => "Engineering investigation only · inactive",
            LearningLifecycle.EvidenceConflict => "Conflicting evidence · investigation required · inactive",
            LearningLifecycle.Retired => "Retired · inactive",
            LearningLifecycle.PolicyConflict => "Related policy conflict or incomplete comparison · evaluation blocked · inactive",
            _ => "Awaiting evaluation"
        };

    internal static IResult LearningDetail(LearningReviewItem item, LearningEvaluationRow[] history, int page)
    {
        var draft = item.Candidate;
        var evaluation = item.Evaluation;
        var engineering = draft.Trigger == LearningTrigger.SuspectedDefect;
        var probe = item.EngineeringProbe;
        var probeText = probe?.Status switch
        {
            EngineeringProbeStatus.Reproduced => "Current isolated backend probe observed a response-contract mismatch",
            EngineeringProbeStatus.NotReproduced => "Mismatch not reproduced by the current isolated backend probe",
            EngineeringProbeStatus.Inconclusive => "Isolated probe inconclusive",
            EngineeringProbeStatus.Unsupported => "No executable probe for this defect scope yet",
            EngineeringProbeStatus.Invalid => "Reproduction record invalid",
            _ => "No executed reproduction recorded"
        };
        var evidence = draft.EvidenceKind == LearningEvidenceKind.Aggregate
            ? $"{draft.FailureCount} failures / {draft.SampleCount} samples" : $"Synthetic scenario: {draft.Fixture}";
        var historyRows = string.Join("", history.Take(50).Select(run => $"""
            <tr><td>{Date(run.CompletedAt)}</td><td>{run.Revision}</td>
            <td>{run.FixtureVersion} / {run.ModelVersion}</td><td>{run.ImprovedCases} / {run.TargetCases}</td>
            <td>{run.MaximumLatencyMs} ms</td><td>{H(run.Block?.ToString() ?? "Recorded offline pass (not verified here)")}</td></tr>
            """));
        var caseRows = "";
        if (evaluation is not null)
        {
            try
            {
                var cases = JsonSerializer.Deserialize<EvaluationCase[]>(evaluation.CasesJson) ?? [];
                caseRows = string.Join("", cases.Take(100).Select(c => $"""
                    <tr><td>{c.FixtureId}</td><td>{H(c.Area.ToString())}</td>
                    <td>{(c.BaselinePassed ? "Pass" : "Fail")}</td><td>{(c.CandidatePassed ? "Pass" : "Fail")}</td></tr>
                    """));
            }
            catch (JsonException) { caseRows = """<tr><td colspan="4">Invalid evaluation evidence.</td></tr>"""; }
        }
        var group = item.Consolidation;
        var relatedRows = string.Join("", (group?.Related ?? []).Select(r => $"""
            <tr><td><a href="/admin/learning/{r.Id}">{H(r.Trigger.ToString())}</a></td>
            <td>{r.BaseVersion.PromptDate:yyyy-MM-dd} / {r.BaseVersion.PromptRevision} / {r.BaseVersion.SkillVersion}</td>
            <td>{H(r.Relation.ToString())}</td><td>{(r.Reviewed ? "Reviewed" : "Open")}</td></tr>
            """));
        var reasons = string.Join("", Enum.GetValues<LearningReviewReason>().Select(reason =>
            $"""<option value="{H(reason.ToString())}">{H(reason.ToString())}</option>"""));
        var decision = item.Decision is { } reviewed ? $"""
            <p>{H(LearningStatus(item))} · {H(reviewed.Reason.ToString())}</p>
            <p>Operator: {H(reviewed.Actor)} · {Date(reviewed.CreatedAt)}</p>
            <p>Bound evaluation: {H(reviewed.EvaluationId?.ToString() ?? "None")} · Candidate version {reviewed.CandidateVersion}</p>
            """ : $"""
            <form method="post" action="/admin/learning/{draft.Id}">
            <input type="hidden" name="fingerprint" value="{H(draft.Fingerprint)}">
            <input type="hidden" name="version" value="{draft.Version}">
            <input type="hidden" name="evaluation" value="{evaluation?.Id.ToString() ?? ""}">
            <label>Decision reason<select name="reason" required><option value="">Select a reason</option>{reasons}</select></label>
            <label class="check"><input type="checkbox" name="confirm" value="yes" required> Confirm this review decision</label>
            <div class="actions" data-admin-action-bar><button name="action" value="request-changes">Request changes</button>
            <button name="action" value="reject">Reject</button>
            <button type="button" disabled aria-describedby="learning-approval-block">Approve</button></div>
            <p class="learning-block" id="learning-approval-block">{(engineering ? "Engineering investigation only. Fix the contract through the normal engineering process; this is never a runtime lesson." : "Approval is unavailable: trusted evaluation and release governance are not enabled.")}</p>
            </form>
            """;
        return Page("AI learning", $"""
            <a class="back" href="/admin/learning">Back to candidate queue</a>
            <section class="panel operations-card learning-state"><header class="operations-card-heading"><h2>Candidate review</h2>{Badge("neutral", "block", "Inactive")}</header><p>{H(LearningStatus(item))}</p><p>Review evidence and record a decision. Approval and runtime activation remain unavailable.</p></section>
            <section class="panel operations-card"><h2>{(engineering ? "Engineering investigation" : "Proposed guidance")}</h2>
            <p>{H(draft.Skill.ToString())} · {H(draft.Trigger.ToString())} · {H(draft.Risk.ToString())}</p>
            <p>Base prompt {draft.PromptDate:yyyy-MM-dd} revision {draft.PromptRevision} · Skill version {draft.SkillVersion}</p>
            <p>Candidate version {draft.Version} · Fingerprint <code>{H(draft.Fingerprint)}</code></p>
            {(item.PredecessorId is { } predecessor ? $"""<p><a href="/admin/learning/{predecessor}">Previous draft</a></p>""" : "")}
            {(item.SuccessorId is { } successor ? $"""<p><a href="/admin/learning/{successor}">Replacement draft</a></p>""" : "")}
            {(draft.DefectCode is { } code && Enum.IsDefined(code) ? $"""<p>Error code: {H(code.ToString())} · Reproduction scenario: {H(EngineeringDefectIntake.FixtureFor(code).ToString())}</p>""" : "")}
            {(engineering ? $"""<h3>Executed reproduction</h3><p>{H(probeText)}{(probe?.FixtureVersion is { } version ? $" · Fixture v{version}" : "")}{(probe?.RecordedAt is { } at ? $" · {Date(at)}" : "")}</p><p>Aggregate counts and reviewed fixture keys are triage evidence, not executed reproduction. Fixture v2 executes backend error response serialization; fixture v3 exercises the authenticated isolated HTTP route with a lookup fault. Neither verifies an installed client or historical deployment. No result authorizes a runtime lesson.</p>""" : "")}
            <h3>{(engineering ? "Engineering action (not runtime guidance)" : "Additive instruction (not deployed)")}</h3><p>{H(draft.Instruction)}</p>
            <h3>Rationale</h3><p>{H(draft.Rationale)}</p><h3>Original evidence snapshot (not added to the ledger)</h3><p>{H(evidence)}</p>
            <h3>Consolidated evidence · completed UTC days, last 90 days</h3>
            <p>{item.Evidence.Windows} non-conflicting windows · {item.Evidence.Failures} failures / {item.Evidence.Samples} samples.</p>
            <p>{(item.Evidence.HasConflict ? "Conflicting window excluded. Lesson evaluation is blocked; retire the candidate or investigate." : "Counts are for triage only, not evaluation or approval.")}</p>
            </section>
            <section class="panel"><h2>Related guidance</h2>
            <p>Representative for review only: {(group?.RepresentativeId is { } representative ? $"""<a href="/admin/learning/{representative}">{representative}</a>""" : "None")}</p>
            <p>{group?.OverlappingUtcDays ?? 0} potentially overlapping UTC days; counts are not combined across candidates. Different base versions are not proof of deployment.</p>
            {(group?.BlocksEvaluation == true ? "<p>Policy conflict or incomplete same-version comparison; investigate before evaluation.</p>" : "")}
            {(relatedRows.Length == 0 ? "<p>No related drafts found.</p>" : $"""
            <div class="scroll learning-evidence-scroll"><table><thead><tr><th>Trigger</th><th>Base version</th><th>Relationship</th><th>Review</th></tr></thead><tbody>{relatedRows}</tbody></table></div>
            """)}
            </section>
            <section class="panel"><h2>Latest evaluation</h2>
            {(evaluation is null ? "<p>No evaluation yet.</p>" : $"""
            <p>Offline synthetic evidence · {H(item.EvidenceStatus switch {
                LearningEvidenceStatus.OfflinePass => "Passed offline gate",
                LearningEvidenceStatus.OfflineBlocked => evaluation.Block?.ToString() ?? "Evaluation blocked",
                _ => "Invalid or stale evaluation provenance"
            })} · Provider cost: none (offline)</p>
            <p>Target improvements {evaluation.ImprovedCases} / {evaluation.TargetCases}; not a statistical estimate.</p>
            <div class="scroll learning-evidence-scroll"><table><thead><tr><th>Fixture</th><th>Area</th><th>Baseline</th><th>Candidate</th></tr></thead>
            <tbody>{caseRows}</tbody></table></div>
            """)}
            </section>
            <section class="panel"><h2>Evaluation history</h2>
            <div class="scroll learning-evidence-scroll"><table><thead><tr><th>Completed</th><th>Run</th><th>Fixture/model</th><th>Improved/target</th><th>Latency</th><th>Result</th></tr></thead>
            <tbody>{historyRows}</tbody></table></div>{Pagination(page, history.Length > 50, "/admin/learning/" + draft.Id)}</section>
            <section class="panel"><h2>Operator review</h2>{decision}</section>
            """);
    }
}
