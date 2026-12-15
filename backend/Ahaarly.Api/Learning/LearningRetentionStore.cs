using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

internal readonly record struct LearningRetentionPolicy(int Days, int BatchSize)
{
    internal static LearningRetentionPolicy Default => new(90, 100);
    internal bool Valid => Days is >= 1 and <= 3650 && BatchSize is >= 1 and <= 100;
}

internal enum LearningRetentionStatus { Completed, InvalidPolicy, WorkerNotQuiescent, Conflict }
internal readonly record struct LearningRetentionResult(LearningRetentionStatus Status,
    int CandidatesDeleted = 0, int EvaluationsDeleted = 0);

// RSI-10: explicit isolated maintenance, never a foreground/chat or production
// scheduled job. Use a fresh context. Retain audit IDs and checkpoint budgets;
// only stale, unreviewed drafts and their stale offline evidence are eligible.
internal sealed class LearningRetentionStore(LearningDraftDb db)
{
    internal async Task<LearningRetentionResult> PurgeAsync(LearningRetentionPolicy policy,
        CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (!policy.Valid) return new(LearningRetentionStatus.InvalidPolicy);
        if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Retention requires a clean context.");
        db.ChangeTracker.Clear();
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        try
        {
            var control = await db.WorkerControls.SingleOrDefaultAsync(x => x.Id == 1, ct);
            if (control is null || control.Restriction is not
                (LearningWorkerRestriction.Paused or LearningWorkerRestriction.Killed))
                return new(LearningRetentionStatus.WorkerNotQuiescent);
            // Hold the versioned control write until commit. Acquisition, resume
            // and evaluation publication cannot race past this maintenance fence.
            var now = db.Now();
            control.Fence(now);
            await db.SaveChangesAsync(ct);
            if (await db.Checkpoints.AnyAsync(x => x.State == LearningJobState.Pending ||
                x.State == LearningJobState.Leased, ct))
                return new(LearningRetentionStatus.WorkerNotQuiescent);

            var cutoff = now.AddDays(-policy.Days);
            var cutoffDay = DateOnly.FromDateTime(cutoff.UtcDateTime).DayNumber;
            var ids = await db.Candidates.AsNoTracking()
                .Where(x => x.State == LearningCandidateState.Draft && x.Version == 1 &&
                    x.CreatedAt < cutoff &&
                    !db.ReviewDecisions.Any(r => r.CandidateId == x.Id) &&
                    !db.RevisionLinks.Any(r => r.PredecessorId == x.Id || r.SuccessorId == x.Id) &&
                    !db.Evaluations.Any(e => e.CandidateId == x.Id &&
                        (!e.OfflineOnly || e.CreatedAt >= cutoff || e.CompletedAt >= cutoff)) &&
                    !db.EvidenceWindows.Any(w => w.CandidateId == x.Id && w.UtcDay >= cutoffDay) &&
                    !db.EngineeringReproductions.Any(r => r.CandidateId == x.Id && r.CreatedAt >= cutoff))
                .OrderBy(x => x.CreatedAt).ThenBy(x => x.Id).Select(x => x.Id)
                .Take(policy.BatchSize).ToArrayAsync(ct);
            if (ids.Length == 0) return new(LearningRetentionStatus.Completed);
            // Restrictive review/evaluation foreign keys remain a last line of
            // defense against a concurrent review. Any partial delete rolls back.
            var evaluations = await db.Evaluations.Where(e => ids.Contains(e.CandidateId) &&
                    e.OfflineOnly && e.CreatedAt < cutoff && e.CompletedAt < cutoff &&
                    !db.ReviewDecisions.Any(r => r.CandidateId == e.CandidateId))
                .ExecuteDeleteAsync(ct);
            await db.EvidenceWindows.Where(w => ids.Contains(w.CandidateId) && w.UtcDay < cutoffDay)
                .ExecuteDeleteAsync(ct);
            await db.EngineeringReproductions.Where(r => ids.Contains(r.CandidateId) && r.CreatedAt < cutoff)
                .ExecuteDeleteAsync(ct);
            var candidates = await db.Candidates.Where(x => ids.Contains(x.Id) &&
                    x.State == LearningCandidateState.Draft && x.Version == 1 && x.CreatedAt < cutoff &&
                    !db.ReviewDecisions.Any(r => r.CandidateId == x.Id) &&
                    !db.RevisionLinks.Any(r => r.PredecessorId == x.Id || r.SuccessorId == x.Id) &&
                    !db.Evaluations.Any(e => e.CandidateId == x.Id) &&
                    !db.EvidenceWindows.Any(w => w.CandidateId == x.Id) &&
                    !db.EngineeringReproductions.Any(r => r.CandidateId == x.Id))
                .ExecuteDeleteAsync(ct);
            if (candidates != ids.Length) return new(LearningRetentionStatus.Conflict);
            // Atomic with the candidate/evidence purge; an offline secondary
            // cannot make a purged source eligible or erase cleanup intent.
            await LearningRecallLifecycle.MarkAsync(db, ids, ct);
            foreach (var id in ids) db.Audit.Add(LearningDraftAuditRow.Expired(id));
            await db.SaveChangesAsync(ct);
            await transaction.CommitAsync(ct);
            return new(LearningRetentionStatus.Completed, candidates, evaluations);
        }
        catch (DbUpdateConcurrencyException) { return new(LearningRetentionStatus.Conflict); }
        finally { db.ChangeTracker.Clear(); }
    }
}
