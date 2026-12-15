using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-14: immutable draft lineage, never an approved or released revision.
internal sealed class LearningRevisionLink : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public Guid PredecessorId { get; private set; }
    public Guid SuccessorId { get; private set; }
    public Guid DecisionId { get; private set; }
    public string Actor { get; private set; } = "";
    private LearningRevisionLink() { }
    internal LearningRevisionLink(Guid predecessor, Guid successor, Guid decision, string actor)
        => (PredecessorId, SuccessorId, DecisionId, Actor) = (predecessor, successor, decision, actor);
}

internal sealed class LearningRevisionStore(LearningDraftDb db)
{
    // One successor for a bound change request. The internal store has no route
    // or capability to approve/deploy, and accepts only code-owned candidates.
    internal async Task<Guid?> CreateSuccessorAsync(Guid predecessorId, string fingerprint,
        int version, Guid decisionId, LearningCandidate replacement, string actor,
        CancellationToken ct = default)
    {
        ArgumentNullException.ThrowIfNull(replacement);
        ct.ThrowIfCancellationRequested();
        if (string.IsNullOrWhiteSpace(actor) || actor.Length > 254 || actor.Any(char.IsControl)) return null;
        if (!await new LearningWorkerControlStore(db).FenceGovernanceAsync(ct)) return null;
        var old = await db.Candidates.AsNoTracking().SingleOrDefaultAsync(x => x.Id == predecessorId, ct);
        var decision = await db.ReviewDecisions.AsNoTracking().SingleOrDefaultAsync(
            x => x.CandidateId == predecessorId, ct);
        if (old is null || old.Fingerprint != fingerprint || old.Version != version ||
            LearningEvidenceProvenance.ReconstructDraft(old) is not { } canonical ||
            decision is null || decision.Id != decisionId || decision.Action != LearningReviewAction.RequestChanges ||
            decision.Fingerprint != fingerprint || decision.CandidateVersion != version ||
            canonical.Skill != replacement.Skill || canonical.Trigger != replacement.Trigger ||
            canonical.DefectCode != replacement.DefectCode ||
            !Newer(canonical.BaseVersion, replacement.BaseVersion) ||
            await db.RevisionLinks.AsNoTracking().AnyAsync(x => x.PredecessorId == predecessorId, ct) ||
            await db.Candidates.AsNoTracking().AnyAsync(x => x.Fingerprint == replacement.Fingerprint, ct))
        {
            db.ChangeTracker.Clear();
            return null;
        }
        var row = new LearningDraftRow(replacement);
        db.Candidates.Add(row);
        db.Audit.Add(new LearningDraftAuditRow(row.Id));
        db.RevisionLinks.Add(new LearningRevisionLink(predecessorId, row.Id, decision.Id, actor));
        try { await db.SaveChangesAsync(ct); return row.Id; }
        catch (DbUpdateConcurrencyException) { db.ChangeTracker.Clear(); return null; }
        catch (DbUpdateException)
        {
            db.ChangeTracker.Clear();
            if (await db.RevisionLinks.AsNoTracking().AnyAsync(x => x.PredecessorId == predecessorId, ct) ||
                await db.Candidates.AsNoTracking().AnyAsync(x => x.Fingerprint == replacement.Fingerprint, ct))
                return null;
            throw;
        }
    }

    private static bool Newer(LearningBaseVersion previous, LearningBaseVersion next)
    {
        var promptOrder = next.PromptDate.CompareTo(previous.PromptDate);
        if (promptOrder == 0) promptOrder = next.PromptRevision.CompareTo(previous.PromptRevision);
        return promptOrder >= 0 && next.SkillVersion >= previous.SkillVersion &&
            (promptOrder > 0 || next.SkillVersion > previous.SkillVersion);
    }
}
