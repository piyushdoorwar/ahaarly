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
    internal EngineeringReproductionRow(LearningDraftRow candidate, EngineeringProbeStatus result)
        => (CandidateId, Fingerprint, FixtureVersion, Code, Result) =
            (candidate.Id, candidate.Fingerprint, EngineeringReproductionStore.FixtureVersion,
                candidate.DefectCode!.Value, result);
}

internal readonly record struct EngineeringProbeObservation(EngineeringProbeStatus Status,
    DateTimeOffset? RecordedAt = null);

// RSI-06/11: explicit offline probes only. This first manifest exercises the
// actual catalog lookup error response constructors. It cannot reproduce an
// Android tool-schema or local persistence failure; report those as unsupported.
internal sealed class EngineeringReproductionStore(LearningDraftDb db)
{
    internal const int FixtureVersion = 1;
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

    private static EngineeringProbeStatus Execute()
    {
        try
        {
            // Frozen expectations are independent of the endpoint result constructors.
            var valid = MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(400), 400, "invalid_barcode") &&
                MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(404), 404, "product_not_found") &&
                MatchesCatalogFailure(ProductLookupEndpoint.LookupFailure(503), 503, "product_lookup_unavailable");
            return valid ? EngineeringProbeStatus.NotReproduced : EngineeringProbeStatus.Reproduced;
        }
        catch (Exception) { return EngineeringProbeStatus.Inconclusive; }
    }

    private static bool Recorded(EngineeringProbeStatus result) => result is
        EngineeringProbeStatus.NotReproduced or EngineeringProbeStatus.Reproduced or EngineeringProbeStatus.Inconclusive;

    internal async Task<EngineeringProbeObservation> ObserveAsync(LearningDraftRow draft, CancellationToken ct)
    {
        if (LearningEvidenceProvenance.ReconstructDraft(draft)?.DefectCode is not { } code)
            return new(EngineeringProbeStatus.Invalid);
        if (!Supports(code)) return new(EngineeringProbeStatus.Unsupported);
        var row = await db.EngineeringReproductions.AsNoTracking().SingleOrDefaultAsync(x =>
            x.CandidateId == draft.Id && x.FixtureVersion == FixtureVersion, ct);
        if (row is null) return new(EngineeringProbeStatus.NotRun);
        return row.Fingerprint == draft.Fingerprint && row.Code == code && Recorded(row.Result) &&
            row.CreatedAt >= draft.CreatedAt && row.CreatedAt <= db.Now()
            ? new(row.Result, row.CreatedAt) : new(EngineeringProbeStatus.Invalid);
    }

    internal async Task<EngineeringProbeObservation> RunAsync(Guid id, string fingerprint, CancellationToken ct = default)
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
            var previous = await ObserveAsync(draft, ct);
            if (previous.Status != EngineeringProbeStatus.NotRun) return previous;
            ct.ThrowIfCancellationRequested();
            var result = Execute();
            ct.ThrowIfCancellationRequested();
            var row = new EngineeringReproductionRow(draft, result);
            db.EngineeringReproductions.Add(row);
            db.Audit.Add(LearningDraftAuditRow.EngineeringProbe(id));
            await db.SaveChangesAsync(ct);
            return new(result, row.CreatedAt);
        }
        catch (DbUpdateConcurrencyException) { return new(EngineeringProbeStatus.Retry); }
        catch (DbUpdateException) { return new(EngineeringProbeStatus.Retry); }
        finally { db.ChangeTracker.Clear(); }
    }
}
