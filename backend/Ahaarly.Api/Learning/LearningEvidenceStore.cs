using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-08/10: one canonical, already aggregated cohort per complete UTC day,
// scoped by the immutable candidate fingerprint. The future trusted adapter
// must guarantee unique execution attribution to exactly one day. No free-text
// source labels, event IDs, account IDs or arbitrary intervals are accepted.
internal sealed class LearningEvidenceWindow : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public Guid CandidateId { get; private set; }
    public int UtcDay { get; private set; }
    public bool Conflict { get; private set; }
    public int Samples { get; private set; }
    public int Failures { get; private set; }
    private LearningEvidenceWindow() { }
    internal LearningEvidenceWindow(Guid candidateId, DateOnly day, int samples, int failures, bool conflict = false)
        => (CandidateId, UtcDay, Samples, Failures, Conflict) =
            (candidateId, day.DayNumber, samples, failures, conflict);
}
internal enum EvidenceAppendStatus { Added, Duplicate, Conflict, Closed, Invalid, Retry }
internal readonly record struct LearningEvidenceSummary(int Windows, long Samples, long Failures, bool HasConflict);

internal sealed class LearningEvidenceStore(LearningDraftDb db)
{
    internal const int LookbackDays = 90;
    private DateOnly Today => DateOnly.FromDateTime(db.Now().UtcDateTime);

    internal async Task<EvidenceAppendStatus> AppendAsync(Guid candidateId, string fingerprint,
        DateOnly day, int samples, int failures, CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (day >= Today || day < Today.AddDays(-LookbackDays)) return EvidenceAppendStatus.Invalid;
        LearningEvidence evidence;
        try { evidence = LearningEvidence.Aggregate(samples, failures); }
        catch (ArgumentException) { return EvidenceAppendStatus.Invalid; }
        if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Evidence intake requires a clean context.");
        db.ChangeTracker.Clear();
        try
        {
            if (!await new LearningWorkerControlStore(db).FenceGovernanceAsync(ct)) return EvidenceAppendStatus.Closed;
            var draft = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == candidateId, ct);
            if (draft is null || draft.Fingerprint != fingerprint ||
                LearningEvidenceProvenance.ReconstructDraft(draft) is not { } canonical)
                return EvidenceAppendStatus.Invalid;
            if (await db.ReviewDecisions.AsNoTracking().AnyAsync(x => x.CandidateId == candidateId, ct))
                return EvidenceAppendStatus.Closed;
            // The same typed admission policy applies to each engineering cohort.
            if (canonical.DefectCode is { } code && !EngineeringDefectIntake.Accepts(canonical.Skill, code, evidence))
                return EvidenceAppendStatus.Invalid;
            var rows = await db.EvidenceWindows.AsNoTracking().Where(x => x.CandidateId == candidateId &&
                x.UtcDay == day.DayNumber).ToArrayAsync(ct);
            if (rows.Any(x => x.Conflict)) return EvidenceAppendStatus.Conflict;
            var prior = rows.SingleOrDefault();
            if (prior is not null && prior.Samples == samples && prior.Failures == failures)
                return EvidenceAppendStatus.Duplicate;
            var conflict = prior is not null;
            db.EvidenceWindows.Add(new(candidateId, day, samples, failures, conflict));
            db.Audit.Add(LearningDraftAuditRow.Evidence(candidateId, conflict));
            if (conflict)
            {
                await LearningRecallLifecycle.MarkAsync(db, [candidateId], ct);
                var jobs = await db.Checkpoints.Where(x => x.CandidateId == candidateId &&
                    (x.State == LearningJobState.Pending || x.State == LearningJobState.Leased)).ToListAsync(ct);
                foreach (var job in jobs) job.Halt(db.Now());
            }
            // The version fence, unique window key, append and audit are atomic.
            await db.SaveChangesAsync(ct);
            return conflict ? EvidenceAppendStatus.Conflict : EvidenceAppendStatus.Added;
        }
        catch (DbUpdateConcurrencyException) { return EvidenceAppendStatus.Retry; }
        catch (DbUpdateException) { return EvidenceAppendStatus.Retry; }
        finally { db.ChangeTracker.Clear(); }
    }

    internal Task<bool> HasConflictAsync(Guid id, CancellationToken ct) =>
        db.EvidenceWindows.AsNoTracking().AnyAsync(x => x.CandidateId == id && x.Conflict, ct);

    internal async Task<LearningEvidenceSummary> SummaryAsync(Guid id, CancellationToken ct)
    {
        var today = Today;
        var from = today.AddDays(-LookbackDays).DayNumber;
        var to = today.DayNumber;
        var rows = await db.EvidenceWindows.AsNoTracking().Where(x => x.CandidateId == id &&
            x.UtcDay >= from && x.UtcDay < to).ToArrayAsync(ct);
        var valid = rows.GroupBy(x => x.UtcDay).Where(g => g.Count() == 1 && !g.Single().Conflict)
            .Select(g => g.Single()).ToArray();
        // The legacy first snapshot has no proven non-overlap and is never added.
        // An old conflict remains a governance block until explicit retirement.
        return new(valid.Length, valid.Sum(x => (long)x.Samples), valid.Sum(x => (long)x.Failures),
            await HasConflictAsync(id, ct));
    }
}
