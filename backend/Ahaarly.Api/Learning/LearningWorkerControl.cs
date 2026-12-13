using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-09/16: persistent restrictive control, not permission to start learning.
// A missing/invalid control row fails closed. Local configuration must still enable
// the isolated worker; neither resume nor a database row activates production.
internal enum LearningWorkerRestriction { None = 0, Paused = 1, Killed = 2 }

internal sealed class LearningWorkerControl
{
    public int Id { get; private set; } = 1;
    public LearningWorkerRestriction Restriction { get; private set; }
    public long Version { get; private set; }
    public DateTimeOffset CreatedAt { get; private set; } = DateTimeOffset.UnixEpoch;
    public DateTimeOffset UpdatedAt { get; private set; } = DateTimeOffset.UnixEpoch;
    public string CreatedBy { get; private set; } = "system";
    public string UpdatedBy { get; private set; } = "system";

    internal LearningWorkerMode Effective(LearningWorkerMode local) => Restriction switch
    {
        LearningWorkerRestriction.Killed => LearningWorkerMode.Killed,
        LearningWorkerRestriction.Paused when local == LearningWorkerMode.Killed => LearningWorkerMode.Killed,
        LearningWorkerRestriction.Paused => LearningWorkerMode.Paused,
        LearningWorkerRestriction.None when Enum.IsDefined(local) => local,
        _ => LearningWorkerMode.Disabled
    };

    internal void Fence(DateTimeOffset now)
    {
        Version++;
        UpdatedAt = now;
    }

    internal bool Change(LearningWorkerRestriction next, DateTimeOffset now)
    {
        if (!Enum.IsDefined(next) || !Enum.IsDefined(Restriction)) return false;
        // Kill is terminal until a separately governed recovery is designed.
        if (Restriction == LearningWorkerRestriction.Killed && next != Restriction) return false;
        if (next == Restriction) return true;
        Restriction = next;
        Fence(now);
        return true;
    }
}

internal sealed class LearningWorkerControlStore(LearningDraftDb db)
{
    internal async Task<LearningWorkerMode> EffectiveAsync(LearningWorkerMode local, CancellationToken ct = default)
    {
        var row = await db.WorkerControls.AsNoTracking().SingleOrDefaultAsync(x => x.Id == 1, ct);
        return row?.Effective(local) ?? LearningWorkerMode.Disabled;
    }

    // A tracked version fence participates in the same EF transaction as lease
    // acquisition/completion/publication. A concurrent pause/kill makes that save fail.
    internal async Task<LearningWorkerControl?> FenceAsync(LearningWorkerMode local,
        bool allowPaused, CancellationToken ct)
    {
        var row = await db.WorkerControls.SingleOrDefaultAsync(x => x.Id == 1, ct);
        if (row is null) return null;
        var effective = row.Effective(local);
        if (effective != LearningWorkerMode.Enabled &&
            !(allowPaused && effective == LearningWorkerMode.Paused &&
              local is LearningWorkerMode.Enabled or LearningWorkerMode.Paused)) return null;
        row.Fence(db.Now());
        return row;
    }

    // Governance shares the execution/retention fence even when paused or killed.
    internal async Task<bool> FenceGovernanceAsync(CancellationToken ct)
    {
        var row = await db.WorkerControls.SingleOrDefaultAsync(x => x.Id == 1, ct);
        if (row is null || !Enum.IsDefined(row.Restriction)) return false;
        row.Fence(db.Now());
        return true;
    }

    // Internal isolated control only. Future operator authorization is not implied.
    // Compare-and-set prevents a stale resume from overriding a newer restriction.
    internal async Task<bool> ChangeAsync(LearningWorkerRestriction next, long expectedVersion,
        CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        var row = await db.WorkerControls.SingleOrDefaultAsync(x => x.Id == 1, ct);
        if (row is null || row.Version != expectedVersion || !row.Change(next, db.Now())) return false;
        if (next == LearningWorkerRestriction.Killed)
        {
            var jobs = await db.Checkpoints.Where(x => x.State == LearningJobState.Pending ||
                x.State == LearningJobState.Leased).ToListAsync(ct);
            foreach (var job in jobs) job.Halt(db.Now());
        }
        try { await db.SaveChangesAsync(ct); return true; }
        catch (DbUpdateConcurrencyException) { db.ChangeTracker.Clear(); return false; }
    }
}
