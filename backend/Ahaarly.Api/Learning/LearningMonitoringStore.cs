using System.Security.Cryptography;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-03/16: code-owned, aggregate-only inputs. No user/event IDs, external text,
// credentials, candidate instructions or runtime promotion capability.
internal readonly record struct LearningMonitoringInput(LearningMetricCohort Baseline,
    LearningMetricCohort Current, LearningMonitoringPolicy Policy)
{
    internal LearningMonitoringInput Utc() => new(
        Baseline with { From = Baseline.From.ToUniversalTime(), Until = Baseline.Until.ToUniversalTime() },
        Current with { From = Current.From.ToUniversalTime(), Until = Current.Until.ToUniversalTime() }, Policy);
}

internal sealed class LearningMonitoringRow : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public string InputHash { get; private set; } = "";
    public string InputJson { get; private set; } = "";
    public LearningSkill Skill { get; private set; }
    public long BaselineTasks { get; private set; }
    public long CurrentTasks { get; private set; }
    public LearningMonitorBlock? Block { get; private set; }
    public LearningWorkerRestriction Before { get; private set; }
    public LearningWorkerRestriction After { get; private set; }
    public long ControlVersion { get; private set; }
    private LearningMonitoringRow() { }

    internal LearningMonitoringRow(LearningMonitoringInput input, string json, string hash,
        LearningMonitorDecision decision, LearningWorkerRestriction before, LearningWorkerControl control)
    {
        InputJson = json;
        InputHash = hash;
        Skill = input.Current.Skill;
        BaselineTasks = input.Baseline.Tasks;
        CurrentTasks = input.Current.Tasks;
        Block = decision.Block;
        Before = before;
        After = control.Restriction;
        ControlVersion = control.Version;
    }
}

internal enum LearningMonitoringStatus { Recorded, Duplicate, Conflict, ControlUnavailable }
internal readonly record struct LearningMonitoringReceipt(LearningMonitoringStatus Status,
    Guid? Id = null, LearningMonitorBlock? Block = null);

internal static class LearningMonitoringGuidance
{
    internal static string For(LearningMonitorBlock? block) => block switch
    {
        null => "Continue independent monitoring; no approval or resume is implied.",
        LearningMonitorBlock.SafetyBreach => "Investigate the safety incident and duplicate prevention; review rollback with the operator.",
        LearningMonitorBlock.OperationalBreach => "Investigate operational failure and review rollback with the operator.",
        LearningMonitorBlock.BudgetBreach => "Review cost and latency budgets and assess rollback with the operator.",
        LearningMonitorBlock.Regression => "Investigate the measured regression and review rollback with the operator.",
        LearningMonitorBlock.InvalidPolicy => "Review the configured monitoring thresholds before another check.",
        LearningMonitorBlock.InsufficientSamples => "Gather sufficient independent samples; do not resume on incomplete evidence.",
        _ => "Verify cohort provenance, compatibility, coverage and freshness before another check."
    };
}

internal sealed class LearningMonitoringStore(LearningDraftDb db)
{
    // Call only from a future independently trusted adapter or isolated tests.
    // This slice does not register a service, scheduler, ingestion endpoint or
    // provider. Exact normalized replays are audit-idempotent and cannot override
    // an explicit later operator decision.
    internal async Task<LearningMonitoringReceipt> RecordAsync(LearningMonitoringInput input,
        CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        if (db.ChangeTracker.HasChanges()) throw new InvalidOperationException("Monitoring requires a clean context.");
        db.ChangeTracker.Clear();
        input = input.Utc();
        var json = JsonSerializer.Serialize(input);
        var hash = Convert.ToHexStringLower(SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(json)));
        var duplicate = await ExistingAsync(hash, ct);
        if (duplicate is not null) return Duplicate(duplicate);
        var control = await db.WorkerControls.SingleOrDefaultAsync(x => x.Id == 1, ct);
        if (control is null || !Enum.IsDefined(control.Restriction))
            return new(LearningMonitoringStatus.ControlUnavailable);
        var before = control.Restriction;
        var now = db.Now();
        var decision = LearningRegressionGuard.Check(input.Baseline, input.Current, input.Policy, now);
        // A block is a persistent safety latch, even if the local worker is off.
        // A pass cannot clear a pause or kill. Fence all observations to protect
        // the recorded restriction from concurrent resume or evaluation writes.
        if (decision.RequiresInvestigation && before == LearningWorkerRestriction.None)
            control.Change(LearningWorkerRestriction.Paused, now);
        else
            control.Fence(now);
        var row = new LearningMonitoringRow(input, json, hash, decision, before, control);
        db.Monitoring.Add(row);
        try
        {
            await db.SaveChangesAsync(ct);
            return new(LearningMonitoringStatus.Recorded, row.Id, row.Block);
        }
        catch (DbUpdateConcurrencyException)
        {
            db.ChangeTracker.Clear();
            duplicate = await ExistingAsync(hash, ct);
            return duplicate is null ? new(LearningMonitoringStatus.Conflict) : Duplicate(duplicate);
        }
        catch (DbUpdateException)
        {
            db.ChangeTracker.Clear();
            duplicate = await ExistingAsync(hash, ct);
            if (duplicate is not null) return Duplicate(duplicate);
            throw;
        }
    }

    internal Task<LearningMonitoringRow[]> RecentAsync(CancellationToken ct = default) =>
        db.Monitoring.AsNoTracking().OrderByDescending(x => x.Id).Take(10).ToArrayAsync(ct);

    internal async Task<LearningWorkerRestriction?> RestrictionAsync(CancellationToken ct = default)
    {
        var row = await db.WorkerControls.AsNoTracking().SingleOrDefaultAsync(x => x.Id == 1, ct);
        return row is not null && Enum.IsDefined(row.Restriction) ? row.Restriction : null;
    }

    private Task<LearningMonitoringRow?> ExistingAsync(string hash, CancellationToken ct) =>
        db.Monitoring.AsNoTracking().SingleOrDefaultAsync(x => x.InputHash == hash, ct);
    private static LearningMonitoringReceipt Duplicate(LearningMonitoringRow row) =>
        new(LearningMonitoringStatus.Duplicate, row.Id, row.Block);
}
