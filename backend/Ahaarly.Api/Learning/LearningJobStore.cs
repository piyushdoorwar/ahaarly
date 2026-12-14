using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-09/10: default-off, typed checkpoint coordination. No provider, user
// credential, chat database, or hosted-service registration is reachable here.
internal enum LearningWorkerMode { Disabled = 0, Enabled, Paused, Killed }
internal enum LearningJobState { Pending = 1, Leased, Completed, Halted }
internal enum LearningJobOutcome { Succeeded = 1, RetryableFailure, PermanentFailure }

internal readonly record struct LearningJobBudget(
    int MaxAttempts, long MaxTokens, decimal MaxCost, long MaxTimeMs, long BackoffMs)
{
    internal bool Valid => MaxAttempts is > 0 and <= 100 &&
        MaxTokens > 0 && MaxCost > 0 && MaxTimeMs is > 0 and <= 86400000 &&
        BackoffMs is > 0 and <= 3600000;
}
internal readonly record struct LearningJobReservation(long Tokens, decimal Cost, long TimeMs)
{
    internal bool Valid => Tokens >= 0 && Cost >= 0 && TimeMs > 0;
}
internal readonly record struct LearningJobLease(Guid JobId, Guid Fence, DateTimeOffset ExpiresAt);

internal sealed class LearningJobCheckpoint
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public string Fingerprint { get; private set; } = "";
    // Historical identity: not a cascading FK, since retention preserves reservations.
    public Guid? CandidateId { get; private set; }
    public LearningJobState State { get; private set; } = LearningJobState.Pending;
    public long Version { get; private set; }
    public int Attempts { get; private set; }
    public long ReservedTokens { get; private set; }
    public decimal ReservedCost { get; private set; }
    public long ReservedTimeMs { get; private set; }
    public Guid? Fence { get; private set; }
    public DateTimeOffset? LeaseUntil { get; private set; }
    public DateTimeOffset NextAttemptAt { get; private set; }
    public DateTimeOffset CreatedAt { get; private set; }
    public DateTimeOffset UpdatedAt { get; private set; }
    public string CreatedBy { get; private set; } = "system";
    public string UpdatedBy { get; private set; } = "system";

    private LearningJobCheckpoint() { }
    internal LearningJobCheckpoint(LearningCandidate candidate, DateTimeOffset now) : this(candidate.Fingerprint, now) { }
    internal LearningJobCheckpoint(string fingerprint, DateTimeOffset now, Guid? candidateId = null)
        => (Fingerprint, CreatedAt, UpdatedAt, NextAttemptAt, CandidateId) = (fingerprint, now, now, now, candidateId);

    internal LearningJobLease? Acquire(LearningJobBudget budget, LearningJobReservation reservation, DateTimeOffset now)
    {
        if (State is LearningJobState.Completed or LearningJobState.Halted) return null;
        if (State == LearningJobState.Leased &&
            (LeaseUntil is not { } expires || now < expires.AddMilliseconds(budget.BackoffMs))) return null;
        if (now < NextAttemptAt) return null;
        // Reserve pessimistically before execution; crashes and retries never refund
        // an uncertain provider charge. Subtraction avoids integer/decimal overflow.
        if (Attempts >= budget.MaxAttempts || ReservedTokens > budget.MaxTokens ||
            ReservedCost > budget.MaxCost || ReservedTimeMs > budget.MaxTimeMs ||
            reservation.Tokens > budget.MaxTokens - ReservedTokens ||
            reservation.Cost > budget.MaxCost - ReservedCost ||
            reservation.TimeMs > budget.MaxTimeMs - ReservedTimeMs)
        {
            Halt(now);
            return null;
        }
        Attempts++;
        ReservedTokens += reservation.Tokens;
        ReservedCost += reservation.Cost;
        ReservedTimeMs += reservation.TimeMs;
        var fence = Guid.NewGuid();
        var until = now.AddMilliseconds(reservation.TimeMs);
        Fence = fence;
        LeaseUntil = until;
        State = LearningJobState.Leased;
        Touch(now);
        return new(Id, fence, until);
    }

    internal bool Owns(LearningJobLease lease, DateTimeOffset now) =>
        Id == lease.JobId && State == LearningJobState.Leased && Fence == lease.Fence &&
        LeaseUntil == lease.ExpiresAt && now < lease.ExpiresAt;

    internal bool Finish(LearningJobLease lease, LearningJobOutcome outcome,
        LearningJobBudget budget, DateTimeOffset now)
    {
        if (!Owns(lease, now)) return false;
        State = outcome switch
        {
            LearningJobOutcome.Succeeded => LearningJobState.Completed,
            LearningJobOutcome.RetryableFailure when Attempts < budget.MaxAttempts => LearningJobState.Pending,
            _ => LearningJobState.Halted
        };
        if (State == LearningJobState.Pending) NextAttemptAt = now.AddMilliseconds(budget.BackoffMs);
        Fence = null;
        LeaseUntil = null;
        Touch(now);
        return true;
    }

    internal void Halt(DateTimeOffset now)
    {
        if (State is LearningJobState.Completed or LearningJobState.Halted) return;
        State = LearningJobState.Halted;
        Fence = null;
        LeaseUntil = null;
        Touch(now);
    }

    private void Touch(DateTimeOffset now)
    {
        Version++;
        UpdatedAt = now;
    }
}

// Use a fresh isolated context per call. The unique fingerprint handles competing
// enqueues and the version token fences competing updates across processes.
internal sealed class LearningJobStore(LearningDraftDb db)
{
    internal async Task<LearningJobLease?> AcquireAsync(LearningCandidate candidate,
        LearningWorkerMode mode, LearningJobBudget budget, LearningJobReservation reservation,
        CancellationToken cancellation = default)
    {
        ArgumentNullException.ThrowIfNull(candidate);
        return await AcquireKeyAsync(candidate.Fingerprint, mode, budget, reservation, cancellation);
    }

    internal async Task<LearningJobLease?> AcquireKeyAsync(string fingerprint,
        LearningWorkerMode mode, LearningJobBudget budget, LearningJobReservation reservation,
        CancellationToken cancellation = default, Guid? requiredDraftId = null)
    {
        cancellation.ThrowIfCancellationRequested();
        if (fingerprint.Length != 64 || !fingerprint.All(Uri.IsHexDigit)) return null;
        if (mode == LearningWorkerMode.Killed)
        {
            await KillKeyAsync(fingerprint, cancellation);
            return null;
        }
        if (mode != LearningWorkerMode.Enabled || !budget.Valid || !reservation.Valid) return null;
        if (await new LearningWorkerControlStore(db).FenceAsync(mode, false, cancellation) is null) return null;
        // RSI-10: a previously loaded draft may have expired while paused. Check
        // identity under the same version fence that excludes concurrent retention.
        if (requiredDraftId is { } id &&
            (!await db.Candidates.AsNoTracking().AnyAsync(x => x.Id == id, cancellation) ||
             await db.ReviewDecisions.AsNoTracking().AnyAsync(x => x.CandidateId == id, cancellation) ||
             await new LearningEvidenceStore(db).HasConflictAsync(id, cancellation) ||
             await new LearningConsolidationStore(db).BlocksEvaluationAsync(id, cancellation)))
        {
            db.ChangeTracker.Clear();
            return null;
        }
        var now = db.Now();
        var row = await db.Checkpoints.SingleOrDefaultAsync(x => x.Fingerprint == fingerprint, cancellation);
        if (row is null)
        {
            row = new LearningJobCheckpoint(fingerprint, now, requiredDraftId);
            db.Checkpoints.Add(row);
        }
        else if (requiredDraftId is not null && row.CandidateId != requiredDraftId)
        {
            db.ChangeTracker.Clear();
            return null;
        }
        var lease = row.Acquire(budget, reservation, now);
        try
        {
            await db.SaveChangesAsync(cancellation);
            return lease;
        }
        catch (DbUpdateConcurrencyException)
        {
            db.ChangeTracker.Clear();
            return null;
        }
        catch (DbUpdateException)
        {
            // A competing insert is safe only when a checkpoint really exists.
            var inserting = db.Entry(row).State == EntityState.Added;
            db.ChangeTracker.Clear();
            if (inserting && await db.Checkpoints.AsNoTracking().AnyAsync(
                x => x.Fingerprint == fingerprint, cancellation)) return null;
            throw;
        }
    }

    internal async Task<bool> FinishAsync(LearningJobLease lease, LearningJobOutcome outcome,
        LearningWorkerMode mode, LearningJobBudget budget, CancellationToken cancellation = default)
    {
        cancellation.ThrowIfCancellationRequested();
        if (!Enum.IsDefined(outcome) || !budget.Valid) return false;
        var row = await db.Checkpoints.SingleOrDefaultAsync(x => x.Id == lease.JobId, cancellation);
        if (row is null) return false;
        if (mode == LearningWorkerMode.Killed)
        {
            row.Halt(db.Now());
            await SaveAsync(cancellation);
            return false;
        }
        // Pausing prevents new leases but allows recording an already completed
        // attempt. Disabled/unknown mode never accepts a completion.
        if (mode is not (LearningWorkerMode.Enabled or LearningWorkerMode.Paused)) return false;
        var control = await new LearningWorkerControlStore(db).FenceAsync(mode,
            outcome != LearningJobOutcome.Succeeded, cancellation);
        if (control is null) return false;
        if (!row.Finish(lease, outcome, budget, db.Now())) return false;
        return await SaveAsync(cancellation);
    }

    internal async Task<bool> KillAsync(LearningCandidate candidate, CancellationToken cancellation = default)
    {
        ArgumentNullException.ThrowIfNull(candidate);
        return await KillKeyAsync(candidate.Fingerprint, cancellation);
    }

    internal async Task<bool> KillKeyAsync(string fingerprint, CancellationToken cancellation = default)
    {
        cancellation.ThrowIfCancellationRequested();
        var row = await db.Checkpoints.SingleOrDefaultAsync(x => x.Fingerprint == fingerprint, cancellation);
        if (row is null) return false;
        row.Halt(db.Now());
        return await SaveAsync(cancellation);
    }

    private async Task<bool> SaveAsync(CancellationToken cancellation)
    {
        try { await db.SaveChangesAsync(cancellation); return true; }
        catch (DbUpdateConcurrencyException) { db.ChangeTracker.Clear(); return false; }
    }
}
