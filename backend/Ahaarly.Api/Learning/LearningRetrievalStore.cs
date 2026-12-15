using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-22: isolated synthetic-only baseline. No DI registration, production migration,
// foreground chat call, free-text ingestion or provider SDK dependency.
internal sealed class LearningRecallEnrollment : LearningDraftMetadata
{
    public Guid SourceId { get; private set; }
    public string Fingerprint { get; private set; } = "";
    public int Revision { get; private set; }
    public long ExpiresUtcTicks { get; private set; }
    private LearningRecallEnrollment() { }
    internal LearningRecallEnrollment(LearningDraftRow row, DateTimeOffset expires)
        => (SourceId, Fingerprint, Revision, ExpiresUtcTicks) = (row.Id, row.Fingerprint, row.Version, expires.UtcTicks);
}

internal sealed class LearningRecallInvalidation : LearningDraftMetadata
{
    public Guid SourceId { get; private set; }
    private LearningRecallInvalidation() { }
    internal LearningRecallInvalidation(Guid id) => SourceId = id;
}

internal readonly record struct LearningRecallScope(LearningSkill Skill, LearningTrigger Trigger, LearningBaseVersion Version)
{
    internal bool Valid => Enum.IsDefined(Skill) && Enum.IsDefined(Trigger) && Version.Valid;
}

// Search is deliberately limited to code-owned terms. No arbitrary user text,
// private chat, nutrition values or identifiers are sent to a provider.
internal enum LearningRecallTerm { Any = 0, Missing, Clarify, Preserve, Receipt, Contract }
internal readonly record struct LearningRecallQuery(LearningRecallScope Scope, LearningRecallTerm Term, int Limit)
{
    internal bool Valid => Scope.Valid && Enum.IsDefined(Term) && Limit is >= 1 and <= 20;
    internal string Text => Term switch
    {
        LearningRecallTerm.Missing => "missing", LearningRecallTerm.Clarify => "clarify",
        LearningRecallTerm.Preserve => "preserve", LearningRecallTerm.Receipt => "receipt",
        LearningRecallTerm.Contract => "contract", _ => ""
    };
}
internal sealed record LearningRecallEvidence(Guid SourceId, int Revision, string Fingerprint,
    LearningRecallScope Scope, SyntheticFixture Fixture, LearningGuidance Guidance, LearningRisk Risk,
    string Instruction, string Rationale, DateTimeOffset CreatedAt, DateTimeOffset ExpiresAt);
internal sealed record LearningReflectionProposal(LearningRecallScope Scope, LearningGuidance Guidance,
    IReadOnlyList<LearningRecallEvidence> Evidence); // suggestion only; never persisted or approved here

// Optional secondary index contract. A concrete adapter is not approved in RSI-22.
// Return only ranked source IDs; every returned item is reconstructed from the DB.
internal interface ILearningRecallIndex
{
    Task RetainAsync(LearningRecallEvidence evidence, CancellationToken ct);
    Task<IReadOnlyList<Guid>> RecallAsync(LearningRecallQuery query, CancellationToken ct);
    Task RemoveAsync(Guid sourceId, CancellationToken ct);
    Task RebuildAsync(LearningRecallScope scope, IReadOnlyList<LearningRecallEvidence> evidence, CancellationToken ct);
}
internal sealed record LearningRecallResult(IReadOnlyList<LearningRecallEvidence> Evidence, bool UsedSecondary);
internal readonly record struct LearningRecallWrite(bool Accepted, bool SecondarySynchronized);
internal sealed record LearningRecallSweep(int Examined, int Invalidated, int Removed, int Pending, int? NextOffset);

// Share the governance transaction: no remote calls and no independent commit.
internal static class LearningRecallLifecycle
{
    internal static async Task MarkAsync(LearningDraftDb db, Guid[] ids, CancellationToken ct)
    {
        var enrolled = await db.RecallEnrollments.AsNoTracking()
            .Where(x => ids.Contains(x.SourceId) &&
                !db.RecallInvalidations.Any(t => t.SourceId == x.SourceId))
            .Select(x => x.SourceId).ToArrayAsync(ct);
        foreach (var id in enrolled)
            if (!db.RecallInvalidations.Local.Any(t => t.SourceId == id))
                db.RecallInvalidations.Add(new LearningRecallInvalidation(id));
    }
}

internal sealed class LearningRetrievalStore(LearningDraftDb db, ILearningRecallIndex? secondary = null)
{
    private const int MaxScan = 100;
    private IQueryable<LearningDraftRow> EligibleSources() => db.Candidates.AsNoTracking().Where(x =>
        x.State == LearningCandidateState.Draft && x.Version == 1 &&
        x.ContractVersion == LearningCandidate.ContractVersion &&
        x.EvidenceKind == LearningEvidenceKind.SyntheticFixture &&
        !db.ReviewDecisions.Any(r => r.CandidateId == x.Id) &&
        !db.RevisionLinks.Any(r => r.PredecessorId == x.Id) &&
        !db.EvidenceWindows.Any(w => w.CandidateId == x.Id && w.Conflict) &&
        !db.RecallInvalidations.Any(r => r.SourceId == x.Id));

    internal async Task<LearningRecallWrite> RetainAsync(Guid sourceId, TimeSpan ttl, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (sourceId == Guid.Empty || ttl <= TimeSpan.Zero || ttl > TimeSpan.FromDays(90)) return new(false, false);
        var row = await EligibleSources().SingleOrDefaultAsync(x => x.Id == sourceId, ct);
        if (row is null || LearningEvidenceProvenance.ReconstructDraft(row) is null) return new(false, false);
        var enrollment = await db.RecallEnrollments.AsNoTracking().SingleOrDefaultAsync(x => x.SourceId == sourceId, ct);
        if (enrollment is null)
        {
            if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Recall enrollment requires a clean context.");
            db.ChangeTracker.Clear();
            if (!await new LearningWorkerControlStore(db).FenceGovernanceAsync(ct)) return new(false, false);
            // Re-read after acquiring the tracked governance fence; a concurrent
            // review, purge or invalidation must win the version check or retry.
            row = await EligibleSources().SingleOrDefaultAsync(x => x.Id == sourceId, ct);
            if (row is null || LearningEvidenceProvenance.ReconstructDraft(row) is null ||
                (await new LearningConsolidationStore(db).InspectAsync(row, ct)).BlocksEvaluation)
            { db.ChangeTracker.Clear(); return new(false, false); }
            enrollment = new(row, db.Now().Add(ttl));
            db.RecallEnrollments.Add(enrollment);
            try { await db.SaveChangesAsync(ct); }
            catch (DbUpdateException)
            {
                db.ChangeTracker.Clear();
                enrollment = await db.RecallEnrollments.AsNoTracking().SingleOrDefaultAsync(x => x.SourceId == sourceId, ct);
                if (enrollment is null) return new(false, false); // retry against current authority
            }
            finally { db.ChangeTracker.Clear(); }
        }
        var current = await FindAsync(sourceId, ct);
        if (current is null) return new(false, false);
        // A retry never extends the original expiry or creates a duplicate.
        var synchronized = await OptionalAsync(index => index.RetainAsync(current, ct), ct);
        if (await FindAsync(sourceId, ct) is null)
        {
            // A provider write may have completed after retirement. Reassert the
            // tombstone/removal even when the first provider response was lost.
            await InvalidateAsync(sourceId, ct);
            return new(false, false);
        }
        return new(true, synchronized);
    }

    private async Task<LearningRecallEvidence?> FindAsync(Guid id, CancellationToken ct)
    {
        var nowTicks = db.Now().UtcTicks;
        var rows = await (from row in EligibleSources()
                          join e in db.RecallEnrollments.AsNoTracking() on row.Id equals e.SourceId
                          where row.Id == id && e.ExpiresUtcTicks > nowTicks
                          select new { row, e }).SingleOrDefaultAsync(ct);
        if (rows is null || Reconstruct(rows.row, rows.e) is not { } evidence ||
            (await new LearningConsolidationStore(db).InspectAsync(rows.row, ct)).BlocksEvaluation)
            return null;
        // Recheck the authoritative enrollment and eligibility after inspecting
        // related policies. Never reconstruct directly from provider evidence.
        var recheckTicks = db.Now().UtcTicks;
        var fingerprint = evidence.Fingerprint;
        var revision = evidence.Revision;
        var expires = evidence.ExpiresAt.UtcTicks;
        return await EligibleSources().AnyAsync(x => x.Id == id && x.Fingerprint == fingerprint && x.Version == revision &&
            db.RecallEnrollments.Any(e => e.SourceId == id && e.Fingerprint == fingerprint &&
                e.Revision == revision && e.ExpiresUtcTicks == expires && e.ExpiresUtcTicks > recheckTicks), ct)
            ? evidence : null;
    }

    private LearningRecallEvidence? Reconstruct(LearningDraftRow row, LearningRecallEnrollment e)
    {
        if (e.Fingerprint != row.Fingerprint || e.Revision != row.Version ||
            e.ExpiresUtcTicks <= db.Now().UtcTicks || e.ExpiresUtcTicks > DateTimeOffset.MaxValue.UtcTicks ||
            LearningEvidenceProvenance.ReconstructDraft(row) is not { } candidate ||
            candidate.Evidence.Fixture is not { } fixture) return null;
        return new(row.Id, row.Version, row.Fingerprint, new(row.Skill, row.Trigger, candidate.BaseVersion),
            fixture, candidate.Guidance, candidate.Risk, candidate.Instruction, candidate.Rationale,
            row.CreatedAt, new DateTimeOffset(e.ExpiresUtcTicks, TimeSpan.Zero));
    }

    private async Task<(LearningRecallEvidence[] Evidence, bool Truncated)> BaselineAsync(LearningRecallQuery query, int limit, CancellationToken ct)
    {
        var scope = query.Scope;
        var term = query.Text;
        var nowTicks = db.Now().UtcTicks;
        var rows = await (from row in EligibleSources()
                          join e in db.RecallEnrollments.AsNoTracking() on row.Id equals e.SourceId
                          where row.Skill == scope.Skill && row.Trigger == scope.Trigger &&
                              row.PromptDate == scope.Version.PromptDate &&
                              row.PromptRevision == scope.Version.PromptRevision &&
                              row.SkillVersion == scope.Version.SkillVersion &&
                              e.ExpiresUtcTicks > nowTicks && e.Fingerprint == row.Fingerprint &&
                              e.Revision == row.Version &&
                              (term == "" || row.Instruction.ToLower().Contains(term) || row.Rationale.ToLower().Contains(term))
                          orderby row.Id
                          select new { row, e }).Take(MaxScan + 1).ToArrayAsync(ct);
        var results = new List<LearningRecallEvidence>();
        foreach (var item in rows.Take(MaxScan))
        {
            if (Reconstruct(item.row, item.e) is null) continue;
            var current = await FindAsync(item.row.Id, ct);
            if (current is not null) results.Add(current);
            if (results.Count >= limit) break;
        }
        return (results.ToArray(), rows.Length > MaxScan);
    }

    internal async Task<LearningRecallResult> RecallAsync(LearningRecallQuery query, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (!query.Valid) return new([], false);
        // Database failures propagate; there is no unverified secondary fallback.
        var snapshot = await BaselineAsync(query, MaxScan, ct);
        var baseline = snapshot.Evidence;
        if (snapshot.Truncated) return new([], false);
        if (secondary is null || baseline.Length == 0) return new(baseline.Take(query.Limit).ToArray(), false);
        IReadOnlyList<Guid>? ids;
        try { ids = await secondary.RecallAsync(query, ct); }
        catch (Exception) when (!ct.IsCancellationRequested) { ids = null; }
        ct.ThrowIfCancellationRequested();
        // Re-read after provider latency. Never return provider text or an untraceable ID.
        snapshot = await BaselineAsync(query, MaxScan, ct);
        if (snapshot.Truncated) return new([], false);
        baseline = snapshot.Evidence;
        var byId = baseline.ToDictionary(x => x.SourceId);
        if (ids is null || ids.Count == 0 || ids.Count > query.Limit ||
            ids.Distinct().Count() != ids.Count || ids.Any(id => !byId.ContainsKey(id)))
            return new(baseline.Take(query.Limit).ToArray(), false);
        return new(ids.Select(id => byId[id]).ToArray(), true);
    }

    // Persist the authoritative tombstone first, including when the index is down.
    // Removing an unknown ID cannot create a new lesson; retries are idempotent.
    internal async Task<LearningRecallWrite> InvalidateAsync(Guid sourceId, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (sourceId == Guid.Empty || !await db.RecallEnrollments.AsNoTracking().AnyAsync(x => x.SourceId == sourceId, ct))
            return new(false, false);
        if (!await db.RecallInvalidations.AsNoTracking().AnyAsync(x => x.SourceId == sourceId, ct))
        {
            if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Recall invalidation requires a clean context.");
            db.ChangeTracker.Clear();
            if (!await new LearningWorkerControlStore(db).FenceGovernanceAsync(ct)) return new(false, false);
            await LearningRecallLifecycle.MarkAsync(db, [sourceId], ct);
            try { await db.SaveChangesAsync(ct); }
            catch (DbUpdateException)
            {
                db.ChangeTracker.Clear();
                if (!await db.RecallInvalidations.AsNoTracking().AnyAsync(x => x.SourceId == sourceId, ct)) return new(false, false);
            }
            finally { db.ChangeTracker.Clear(); }
        }
        return new(true, await OptionalAsync(index => index.RemoveAsync(sourceId, ct), ct));
    }
    internal Task<LearningRecallWrite> RemoveAsync(Guid sourceId, CancellationToken ct = default) => InvalidateAsync(sourceId, ct);

    internal async Task<LearningRecallWrite> RebuildAsync(LearningRecallScope scope, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (!scope.Valid) return new(false, false);
        var query = new LearningRecallQuery(scope, LearningRecallTerm.Any, 20);
        var snapshot = await BaselineAsync(query, MaxScan, ct);
        // Never silently truncate an index rebuild, even if some scanned rows
        // failed canonical reconstruction and the reconstructed count is small.
        if (snapshot.Truncated) return new(false, false);
        var synchronized = await OptionalAsync(index => index.RebuildAsync(scope, snapshot.Evidence, ct), ct);
        var after = await BaselineAsync(query, MaxScan, ct);
        if (after.Truncated || !snapshot.Evidence.SequenceEqual(after.Evidence))
        {
            // A concurrent invalidation/expiry may have raced the rebuild.
            // Do not report synchronized; compensate removed IDs, then retry
            // the full scope against the latest authority if desired.
            foreach (var old in snapshot.Evidence)
                if (await FindAsync(old.SourceId, ct) is null) await InvalidateAsync(old.SourceId, ct);
            return new(false, false);
        }
        return new(true, synchronized);
    }

    // Explicit bounded maintenance only. Immutable enrollments/tombstones remain
    // as non-personal audit IDs after purge. No success marker can hide a later
    // stale provider write: every full sweep reasserts all invalidated removals.
    // Continue from NextOffset until null, then start a new pass at zero.
    internal async Task<LearningRecallSweep> ReconcileAsync(int offset = 0, int batchSize = 100,
        CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (offset < 0 || batchSize is < 1 or > MaxScan) throw new ArgumentOutOfRangeException();
        var ids = await db.RecallEnrollments.AsNoTracking().OrderBy(x => x.SourceId)
            .Skip(offset).Take(batchSize + 1).Select(x => x.SourceId).ToArrayAsync(ct);
        var invalidated = 0;
        var removed = 0;
        var pending = 0;
        foreach (var id in ids.Take(batchSize))
        {
            if (await FindAsync(id, ct) is not null) continue;
            var result = await InvalidateAsync(id, ct);
            if (result.Accepted) invalidated++;
            if (result.SecondarySynchronized) removed++;
            else pending++;
        }
        return new(Math.Min(ids.Length, batchSize), invalidated, removed, pending,
            ids.Length > batchSize ? checked(offset + batchSize) : null);
    }

    internal async Task<LearningReflectionProposal?> ReflectAsync(LearningRecallQuery query, CancellationToken ct = default)
    {
        var recall = await RecallAsync(query, ct);
        if (recall.Evidence.Count == 0 || recall.Evidence.Select(x => x.Guidance).Distinct().Count() != 1)
            return null;
        return new(query.Scope, recall.Evidence[0].Guidance, recall.Evidence);
    }

    private async Task<bool> OptionalAsync(Func<ILearningRecallIndex, Task> action, CancellationToken ct)
    {
        if (secondary is null) return false;
        try { await action(secondary); ct.ThrowIfCancellationRequested(); return true; }
        catch (Exception) when (!ct.IsCancellationRequested) { return false; }
    }
}
