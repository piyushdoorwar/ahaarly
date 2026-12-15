using Microsoft.EntityFrameworkCore;

namespace Ahaarly.Api.Learning;

// RSI-10: isolated draft-only model. Not registered in Program, not part of CatalogDb,
// and has no production connection string. Versioned PostgreSQL SQL is applied only by
// the explicit isolated LearningPostgresMigration maintenance entry point.
internal sealed class LearningDraftDb(DbContextOptions<LearningDraftDb> options, TimeProvider? time = null)
    : DbContext(options)
{
    internal DbSet<LearningDraftRow> Candidates => Set<LearningDraftRow>();
    internal DbSet<LearningDraftAuditRow> Audit => Set<LearningDraftAuditRow>();
    internal DbSet<LearningJobCheckpoint> Checkpoints => Set<LearningJobCheckpoint>();
    internal DbSet<LearningWorkerControl> WorkerControls => Set<LearningWorkerControl>();
    internal DbSet<LearningEvaluationRow> Evaluations => Set<LearningEvaluationRow>();
    internal DbSet<LearningReviewDecision> ReviewDecisions => Set<LearningReviewDecision>();
    internal DbSet<LearningRevisionLink> RevisionLinks => Set<LearningRevisionLink>();
    internal DbSet<LearningMonitoringRow> Monitoring => Set<LearningMonitoringRow>();
    internal DbSet<LearningEvidenceWindow> EvidenceWindows => Set<LearningEvidenceWindow>();
    internal DbSet<EngineeringReproductionRow> EngineeringReproductions => Set<EngineeringReproductionRow>();
    internal DbSet<LearningRecallEnrollment> RecallEnrollments => Set<LearningRecallEnrollment>();
    internal DbSet<LearningRecallInvalidation> RecallInvalidations => Set<LearningRecallInvalidation>();
    internal DateTimeOffset Now()
    {
        var now = (time ?? TimeProvider.System).GetUtcNow();
        return now.AddTicks(-(now.Ticks % 10));
    }

    protected override void OnModelCreating(ModelBuilder model)
    {
        var candidates = model.Entity<LearningDraftRow>();
        candidates.ToTable("candidates", "learning");
        candidates.HasKey(row => row.Id);
        candidates.Property(row => row.Id).ValueGeneratedNever();
        candidates.Property(row => row.Fingerprint).HasMaxLength(64);
        candidates.HasIndex(row => row.Fingerprint).IsUnique();
        candidates.Property(row => row.State).HasConversion<string>().HasMaxLength(16);
        candidates.Property(row => row.Version).IsConcurrencyToken();
        candidates.Property(row => row.Instruction).HasMaxLength(320);
        candidates.Property(row => row.Rationale).HasMaxLength(320);
        candidates.HasIndex(row => row.CreatedAt);
        candidates.HasIndex(row => new { row.Skill, row.Trigger, row.PromptDate, row.PromptRevision, row.SkillVersion });

        // Isolated RSI-22 PoC. IDs are retained even if the source is purged;
        // recall always joins the authoritative candidate, never a copied lesson.
        var enrollments = model.Entity<LearningRecallEnrollment>();
        enrollments.ToTable("recall_enrollments", "learning");
        enrollments.HasKey(x => x.SourceId);
        enrollments.Property(x => x.SourceId).ValueGeneratedNever();
        enrollments.Property(x => x.Fingerprint).HasMaxLength(64);
        enrollments.HasIndex(x => x.ExpiresUtcTicks);
        var invalidations = model.Entity<LearningRecallInvalidation>();
        invalidations.ToTable("recall_invalidations", "learning");
        invalidations.HasKey(x => x.SourceId);
        invalidations.Property(x => x.SourceId).ValueGeneratedNever();

        var windows = model.Entity<LearningEvidenceWindow>();
        windows.ToTable("evidence_windows", "learning");
        windows.HasKey(row => row.Id);
        windows.Property(row => row.Id).ValueGeneratedNever();
        windows.HasIndex(row => new { row.CandidateId, row.UtcDay, row.Conflict }).IsUnique();
        windows.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.CandidateId)
            .OnDelete(DeleteBehavior.Restrict);

        var reproductions = model.Entity<EngineeringReproductionRow>();
        reproductions.ToTable("engineering_reproductions", "learning");
        reproductions.HasKey(row => row.Id);
        reproductions.Property(row => row.Id).ValueGeneratedNever();
        reproductions.Property(row => row.Fingerprint).HasMaxLength(64);
        reproductions.HasIndex(row => new { row.CandidateId, row.FixtureVersion }).IsUnique();
        reproductions.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.CandidateId)
            .OnDelete(DeleteBehavior.Restrict);

        var audit = model.Entity<LearningDraftAuditRow>();
        audit.ToTable("audit_entries", "learning");
        audit.HasKey(row => row.Id);
        audit.Property(row => row.Id).ValueGeneratedNever();
        audit.Property(row => row.Action).HasMaxLength(32);
        // RSI-10: historical candidate IDs survive retention of the underlying
        // draft. Review decisions retain their restrictive foreign keys.
        audit.HasIndex(row => row.CandidateId);
        var checkpoints = model.Entity<LearningJobCheckpoint>();
        checkpoints.ToTable("job_checkpoints", "learning");
        checkpoints.HasKey(row => row.Id);
        checkpoints.Property(row => row.Id).ValueGeneratedNever();
        checkpoints.Property(row => row.Fingerprint).HasMaxLength(64);
        checkpoints.HasIndex(row => row.Fingerprint).IsUnique();
        checkpoints.HasIndex(row => row.CandidateId);
        checkpoints.Property(row => row.State).HasConversion<string>().HasMaxLength(16);
        checkpoints.Property(row => row.Version).IsConcurrencyToken();
        checkpoints.Property(row => row.ReservedCost).HasPrecision(24, 12);
        var worker = model.Entity<LearningWorkerControl>();
        worker.ToTable("worker_control", "learning");
        worker.HasKey(row => row.Id);
        worker.Property(row => row.Id).ValueGeneratedNever();
        worker.Property(row => row.Restriction).HasConversion<string>().HasMaxLength(16);
        worker.Property(row => row.Version).IsConcurrencyToken();
        worker.HasData(new LearningWorkerControl());
        var evaluations = model.Entity<LearningEvaluationRow>();
        evaluations.ToTable("evaluations", "learning");
        evaluations.HasKey(row => row.Id);
        evaluations.Property(row => row.Id).ValueGeneratedNever();
        evaluations.Property(row => row.RunKey).HasMaxLength(64);
        evaluations.HasIndex(row => row.RunKey).IsUnique();
        evaluations.Property(row => row.CandidateFingerprint).HasMaxLength(64);
        evaluations.Property(row => row.CasesJson).HasMaxLength(16000);
        evaluations.Property(row => row.PolicyJson).HasMaxLength(2000);
        evaluations.Property(row => row.TotalCost).HasPrecision(24, 12);
        evaluations.Property(row => row.Block).HasConversion<string>().HasMaxLength(40);
        // SQLite's test provider cannot compare DateTimeOffset values in SQL.
        // Store UTC ticks for these dates only there; PostgreSQL keeps UTC timestamps.
        if (Database.ProviderName == "Microsoft.EntityFrameworkCore.Sqlite")
        {
            candidates.Property(row => row.CreatedAt).HasConversion(v => v.UtcTicks,
                v => new DateTimeOffset(v, TimeSpan.Zero));
            reproductions.Property(row => row.CreatedAt).HasConversion(v => v.UtcTicks,
                v => new DateTimeOffset(v, TimeSpan.Zero));
            evaluations.Property(row => row.CreatedAt).HasConversion(v => v.UtcTicks,
                v => new DateTimeOffset(v, TimeSpan.Zero));
            evaluations.Property(row => row.CompletedAt).HasConversion(v => v.UtcTicks,
                v => new DateTimeOffset(v, TimeSpan.Zero));
            checkpoints.Property(row => row.LeaseUntil).HasConversion<long?>(
                v => v.HasValue ? v.Value.UtcTicks : null,
                v => v.HasValue ? new DateTimeOffset(v.Value, TimeSpan.Zero) : null);
        }
        evaluations.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.CandidateId)
            .OnDelete(DeleteBehavior.Restrict);
        var decisions = model.Entity<LearningReviewDecision>();
        decisions.ToTable("review_decisions", "learning");
        decisions.HasKey(row => row.Id);
        decisions.Property(row => row.Id).ValueGeneratedNever();
        decisions.HasIndex(row => row.CandidateId).IsUnique();
        decisions.Property(row => row.Fingerprint).HasMaxLength(64);
        decisions.Property(row => row.Actor).HasMaxLength(254);
        decisions.Property(row => row.Action).HasConversion<string>().HasMaxLength(24);
        decisions.Property(row => row.Reason).HasConversion<string>().HasMaxLength(32);
        decisions.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.CandidateId)
            .OnDelete(DeleteBehavior.Restrict);
        decisions.HasOne<LearningEvaluationRow>().WithMany().HasForeignKey(row => row.EvaluationId)
            .OnDelete(DeleteBehavior.Restrict);
        var links = model.Entity<LearningRevisionLink>();
        links.ToTable("revision_links", "learning");
        links.HasKey(row => row.Id);
        links.Property(row => row.Id).ValueGeneratedNever();
        links.HasIndex(row => row.PredecessorId).IsUnique();
        links.HasIndex(row => row.SuccessorId).IsUnique();
        links.Property(row => row.Actor).HasMaxLength(254);
        links.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.PredecessorId)
            .OnDelete(DeleteBehavior.Restrict);
        links.HasOne<LearningDraftRow>().WithMany().HasForeignKey(row => row.SuccessorId)
            .OnDelete(DeleteBehavior.Restrict);
        links.HasOne<LearningReviewDecision>().WithMany().HasForeignKey(row => row.DecisionId)
            .OnDelete(DeleteBehavior.Restrict);
        var monitoring = model.Entity<LearningMonitoringRow>();
        monitoring.ToTable("monitoring", "learning");
        monitoring.HasKey(row => row.Id);
        monitoring.Property(row => row.Id).ValueGeneratedNever();
        monitoring.Property(row => row.InputHash).HasMaxLength(64);
        monitoring.HasIndex(row => row.InputHash).IsUnique();
        monitoring.Property(row => row.InputJson).HasMaxLength(8192);
        monitoring.Property(row => row.Block).HasConversion<string>().HasMaxLength(40);
        monitoring.Property(row => row.Before).HasConversion<string>().HasMaxLength(16);
        monitoring.Property(row => row.After).HasConversion<string>().HasMaxLength(16);
        foreach (var entity in model.Model.GetEntityTypes())
        {
            model.Entity(entity.ClrType).Property("CreatedBy").HasMaxLength(32);
            model.Entity(entity.ClrType).Property("UpdatedBy").HasMaxLength(32);
        }
    }

    private void StampAndGuard()
    {
        // Ordinary tracked writes remain append-only. The dedicated retention
        // store uses bounded, fenced set-based deletes, never tracked mutation.
        foreach (var entry in ChangeTracker.Entries<LearningDraftMetadata>())
        {
            if (entry.State is EntityState.Modified or EntityState.Deleted)
                throw new InvalidOperationException("Learning draft history is immutable.");
            if (entry.State == EntityState.Added)
                entry.Entity.Stamp(Now());
        }
    }
    public override int SaveChanges(bool acceptAllChangesOnSuccess)
    {
        StampAndGuard();
        return base.SaveChanges(acceptAllChangesOnSuccess);
    }
    public override Task<int> SaveChangesAsync(bool acceptAllChangesOnSuccess, CancellationToken cancellationToken = default)
    {
        StampAndGuard();
        return base.SaveChangesAsync(acceptAllChangesOnSuccess, cancellationToken);
    }
}

internal abstract class LearningDraftMetadata
{
    public DateTimeOffset CreatedAt { get; private set; }
    public DateTimeOffset UpdatedAt { get; private set; }
    public string CreatedBy { get; private set; } = "system";
    public string UpdatedBy { get; private set; } = "system";
    internal void Stamp(DateTimeOffset now) => (CreatedAt, UpdatedAt, CreatedBy, UpdatedBy) = (now, now, "system", "system");
}

internal sealed class LearningDraftRow : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public string Fingerprint { get; private set; } = "";
    public int Version { get; private set; } = 1;
    public int ContractVersion { get; private set; } = LearningCandidate.ContractVersion;
    public LearningCandidateState State { get; private set; } = LearningCandidateState.Draft;
    public LearningSkill Skill { get; private set; }
    public LearningTrigger Trigger { get; private set; }
    public LearningGuidance Guidance { get; private set; }
    public LearningRisk Risk { get; private set; }
    public EngineeringDefectCode? DefectCode { get; private set; }
    public DateOnly PromptDate { get; private set; }
    public int PromptRevision { get; private set; }
    public int SkillVersion { get; private set; }
    public string Instruction { get; private set; } = "";
    public string Rationale { get; private set; } = "";
    public LearningEvidenceKind EvidenceKind { get; private set; }
    public int? SampleCount { get; private set; }
    public int? FailureCount { get; private set; }
    public SyntheticFixture? Fixture { get; private set; }

    private LearningDraftRow() { } // EF
    internal LearningDraftRow(LearningCandidate candidate)
    {
        Fingerprint = candidate.Fingerprint;
        Skill = candidate.Skill;
        Trigger = candidate.Trigger;
        Guidance = candidate.Guidance;
        Risk = candidate.Risk;
        DefectCode = candidate.DefectCode;
        PromptDate = candidate.BaseVersion.PromptDate;
        PromptRevision = candidate.BaseVersion.PromptRevision;
        SkillVersion = candidate.BaseVersion.SkillVersion;
        Instruction = candidate.Instruction;
        Rationale = candidate.Rationale;
        EvidenceKind = candidate.Evidence.Kind;
        SampleCount = candidate.Evidence.SampleCount;
        FailureCount = candidate.Evidence.FailureCount;
        Fixture = candidate.Evidence.Fixture;
    }
}

internal sealed class LearningDraftAuditRow : LearningDraftMetadata
{
    public Guid Id { get; private set; } = Guid.CreateVersion7();
    public Guid CandidateId { get; private set; }
    public string Action { get; private set; } = "draft_created";
    public int CandidateVersion { get; private set; } = 1;
    private LearningDraftAuditRow() { } // EF
    internal LearningDraftAuditRow(Guid id) => CandidateId = id;
    internal static LearningDraftAuditRow Expired(Guid id) =>
        new(id) { Action = "draft_expired" };
    internal static LearningDraftAuditRow EngineeringProbe(Guid id) =>
        new(id) { Action = "engineering_probe_recorded" };
    internal static LearningDraftAuditRow Evidence(Guid id, bool conflict) =>
        new(id) { Action = conflict ? "evidence_conflict" : "evidence_added" };
}

internal readonly record struct LearningDraftReceipt(Guid CandidateId, bool Created);

// This is not a runtime lesson provider. Use a fresh isolated context per submission.
internal sealed class LearningDraftStore(LearningDraftDb db)
{
    internal async Task<LearningDraftReceipt> SubmitAsync(LearningCandidate candidate, CancellationToken cancellation = default)
    {
        ArgumentNullException.ThrowIfNull(candidate);
        cancellation.ThrowIfCancellationRequested();
        if (await ExistingAsync(candidate.Fingerprint, cancellation) is { } existing)
            return new(existing, false);

        var row = new LearningDraftRow(candidate);
        var audit = new LearningDraftAuditRow(row.Id);
        db.Candidates.Add(row);
        db.Audit.Add(audit);
        try
        {
            // EF relational SaveChanges atomically writes the draft and its audit record.
            await db.SaveChangesAsync(cancellation);
            return new(row.Id, true);
        }
        catch (DbUpdateException)
        {
            db.Entry(audit).State = EntityState.Detached;
            db.Entry(row).State = EntityState.Detached;
            // The unique fingerprint also handles two concurrent submissions. Only an
            // actual existing draft receipt can resolve a conflict; other failures propagate.
            if (await ExistingAsync(candidate.Fingerprint, cancellation) is { } winner)
                return new(winner, false);
            throw;
        }
    }

    private Task<Guid?> ExistingAsync(string fingerprint, CancellationToken cancellation) =>
        db.Candidates.AsNoTracking().Where(row => row.Fingerprint == fingerprint)
            .Select(row => (Guid?)row.Id).SingleOrDefaultAsync(cancellation);
}
