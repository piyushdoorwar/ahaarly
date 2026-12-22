using Ahaarly.Api.Credits;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Design;

namespace Ahaarly.Api.Catalog;

/// <summary>PB-15: who a write is attributed to. Set once per request; never an account ID.</summary>
internal sealed class RowActor
{
    internal const string App = "app";
    internal const string System = "system";
    public string Name { get; set; } = System;
}

/// <summary>PB-15: row metadata, set by <see cref="CatalogDb"/> on every save.</summary>
internal abstract class TrackedRow
{
    public DateTimeOffset CreatedAt { get; set; }
    public string CreatedBy { get; set; } = RowActor.System;
    public DateTimeOffset UpdatedAt { get; set; }
    public string UpdatedBy { get; set; } = RowActor.System;
}

internal sealed class CatalogDb(DbContextOptions<CatalogDb> options, TimeProvider? time = null, RowActor? actor = null)
    : DbContext(options)
{
    internal const string CatalogSchema = "catalog";
    internal const string IdentitySchema = "identity";
    internal const string CreditsSchema = "credits";

    internal DbSet<CatalogProduct> Products => Set<CatalogProduct>();
    internal DbSet<CatalogRevision> Revisions => Set<CatalogRevision>();
    internal DbSet<CatalogDraft> Drafts => Set<CatalogDraft>();
    internal DbSet<CatalogAudit> Audit => Set<CatalogAudit>();
    internal DbSet<CatalogDemandCounter> DemandCounters => Set<CatalogDemandCounter>();
    internal DbSet<UserAccount> Users => Set<UserAccount>();
    internal DbSet<UserSession> Sessions => Set<UserSession>();
    internal DbSet<AiReplyReport> Reports => Set<AiReplyReport>();
    internal DbSet<AccountDeletion> Deletions => Set<AccountDeletion>();
    internal DbSet<AdminAiKey> AiKeys => Set<AdminAiKey>();
    internal DbSet<AdminAiCheck> AiChecks => Set<AdminAiCheck>();
    internal DbSet<HostedAiKey> HostedAiKeys => Set<HostedAiKey>();
    internal DbSet<RateCardVersion> RateCardVersions => Set<RateCardVersion>();
    internal DbSet<RateCardModel> RateCardModels => Set<RateCardModel>();
    internal DbSet<HostedAiSettingsVersion> HostedAiSettingsVersions => Set<HostedAiSettingsVersion>();
    internal DbSet<AccountCredit> AccountCredits => Set<AccountCredit>();
    internal DbSet<CreditLot> CreditLots => Set<CreditLot>();
    internal DbSet<CreditLedgerEntry> CreditLedgerEntries => Set<CreditLedgerEntry>();
    internal DbSet<HostedAiRequest> HostedAiRequests => Set<HostedAiRequest>();
    internal DbSet<CreditVoucher> CreditVouchers => Set<CreditVoucher>();
    internal DbSet<VoucherRedemption> VoucherRedemptions => Set<VoucherRedemption>();
    internal DbSet<PlayPurchase> PlayPurchases => Set<PlayPurchase>();
    internal DbSet<AdminAdjustment> AdminAdjustments => Set<AdminAdjustment>();
    internal DbSet<AccountLookupCount> AccountLookupCounts => Set<AccountLookupCount>();
    internal DbSet<HostedAiPauseCount> HostedAiPauseCounts => Set<HostedAiPauseCount>();
    internal DbSet<PlayIntegrityCheck> PlayIntegrityChecks => Set<PlayIntegrityCheck>();
    internal DbSet<PlayIntegritySettingsVersion> PlayIntegritySettingsVersions => Set<PlayIntegritySettingsVersion>();
    internal DbSet<PlayAccountRef> PlayAccountRefs => Set<PlayAccountRef>();
    internal DbSet<PlayBillingSettingsVersion> PlayBillingSettingsVersions => Set<PlayBillingSettingsVersion>();
    internal DbSet<PlayPackTableVersion> PlayPackTableVersions => Set<PlayPackTableVersion>();
    internal DbSet<PlayPack> PlayPacks => Set<PlayPack>();
    internal DbSet<PlayEvent> PlayEvents => Set<PlayEvent>();

    internal string Actor => actor?.Name ?? RowActor.System;

    /// <summary>The current time at the precision PostgreSQL stores.</summary>
    internal DateTimeOffset Now()
    {
        var now = (time ?? TimeProvider.System).GetUtcNow();
        return now.AddTicks(-(now.Ticks % 10));
    }

    public override int SaveChanges(bool acceptAllChangesOnSuccess)
    {
        Stamp();
        return base.SaveChanges(acceptAllChangesOnSuccess);
    }

    public override Task<int> SaveChangesAsync(bool acceptAllChangesOnSuccess, CancellationToken cancellation = default)
    {
        Stamp();
        return base.SaveChangesAsync(acceptAllChangesOnSuccess, cancellation);
    }

    private void Stamp()
    {
        var now = Now();
        foreach (var entry in ChangeTracker.Entries<TrackedRow>())
        {
            if (entry.State == EntityState.Added)
            {
                entry.Entity.CreatedAt = now;
                entry.Entity.CreatedBy = Actor;
            }
            else if (entry.State != EntityState.Modified)
                continue;
            else
            {
                entry.Property(row => row.CreatedAt).IsModified = false;
                entry.Property(row => row.CreatedBy).IsModified = false;
            }
            entry.Entity.UpdatedAt = now;
            entry.Entity.UpdatedBy = Actor;
        }
    }

    protected override void OnModelCreating(ModelBuilder model)
    {
        var products = model.Entity<CatalogProduct>();
        products.ToTable("products", CatalogSchema);
        products.HasKey(row => row.Id);
        products.Property(row => row.Id).ValueGeneratedNever();
        products.Property(row => row.Barcode).HasMaxLength(14);
        products.HasIndex(row => row.Barcode).IsUnique();
        products.Property(row => row.Document).HasColumnType("jsonb");
        products.Property(row => row.Version).IsConcurrencyToken();
        products.Property(row => row.Served).IsConcurrencyToken();
        products.HasIndex(row => new { row.UpdatedAt, row.Barcode });

        var revisions = model.Entity<CatalogRevision>();
        revisions.ToTable("revisions", CatalogSchema);
        revisions.HasKey(row => new { row.ProductId, row.Version });
        revisions.Property(row => row.Document).HasColumnType("jsonb");
        revisions.HasOne<CatalogProduct>().WithMany().HasForeignKey(row => row.ProductId)
            .OnDelete(DeleteBehavior.Cascade);

        var drafts = model.Entity<CatalogDraft>();
        drafts.ToTable("drafts", CatalogSchema);
        drafts.HasKey(row => row.Id);
        drafts.Property(row => row.Id).ValueGeneratedNever();
        drafts.Property(row => row.Document).HasColumnType("jsonb");
        drafts.Property(row => row.Channel).HasDefaultValue("android");
        drafts.HasIndex(row => new { row.Barcode, row.ReviewedAt });
        drafts.HasIndex(row => new { row.ReviewedAt, row.CreatedAt });
        drafts.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.SubmitterId)
            .OnDelete(DeleteBehavior.SetNull);

        var audit = model.Entity<CatalogAudit>();
        audit.ToTable("audit_entries", CatalogSchema);
        audit.HasKey(row => row.Id);
        audit.Property(row => row.Id).ValueGeneratedNever();
        audit.HasIndex(row => new { row.Barcode, row.CreatedAt });
        audit.Property(row => row.Before).HasColumnType("jsonb");
        audit.Property(row => row.After).HasColumnType("jsonb");

        // AV-01: ciphertext only. The encryption key is configuration, never stored here.
        var aiKey = model.Entity<AdminAiKey>();
        aiKey.ToTable("admin_ai_keys", CatalogSchema);
        aiKey.HasKey(row => row.Email);
        aiKey.Property(row => row.Email).HasMaxLength(320).ValueGeneratedNever();
        aiKey.Property(row => row.Ciphertext).HasMaxLength(1024);
        aiKey.Property(row => row.Model).HasMaxLength(100);

        // AV-11, AV-21: validated results per exact draft revision; no bodies, no key.
        var aiCheck = model.Entity<AdminAiCheck>();
        aiCheck.ToTable("admin_ai_checks", CatalogSchema);
        aiCheck.HasKey(row => row.Id);
        aiCheck.Property(row => row.Id).ValueGeneratedNever();
        aiCheck.Property(row => row.Barcode).HasMaxLength(14);
        aiCheck.Property(row => row.Operator).HasMaxLength(320);
        aiCheck.Property(row => row.Model).HasMaxLength(100);
        aiCheck.Property(row => row.Outcome).HasMaxLength(16);
        aiCheck.Property(row => row.Failure).HasMaxLength(300);
        aiCheck.Property(row => row.CostEstimate).HasPrecision(12, 4);
        aiCheck.Property(row => row.Result).HasColumnType("jsonb");
        aiCheck.HasIndex(row => new { row.DraftId, row.CheckedAt });
        aiCheck.HasIndex(row => new { row.Barcode, row.CheckedAt });
        aiCheck.HasIndex(row => new { row.Operator, row.CheckedAt });

        // OB-L5: aggregate counts only; deliberately no per-request audit metadata.
        var demand = model.Entity<CatalogDemandCounter>();
        demand.ToTable("demand_counters", CatalogSchema);
        demand.HasKey(row => row.Barcode);
        demand.Property(row => row.Barcode).HasMaxLength(14).ValueGeneratedNever();

        var quota = model.Entity<CatalogDraftQuota>();
        quota.ToTable("draft_quotas", CatalogSchema);
        quota.HasKey(row => new { row.UserId, row.Day });
        quota.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var users = model.Entity<UserAccount>();
        users.ToTable("users", IdentitySchema);
        users.HasKey(user => user.Id);
        users.Property(user => user.Id).ValueGeneratedNever();
        users.Property(user => user.GoogleSub).HasMaxLength(128);
        users.HasIndex(user => user.GoogleSub).IsUnique();
        users.Property(user => user.Email).HasMaxLength(320);
        users.HasIndex(user => user.Email);
        users.HasIndex(user => new { user.WaitlistedAt, user.Id });
        users.Property(user => user.DisplayName).HasMaxLength(200);
        users.Property(user => user.PictureUrl).HasMaxLength(1024);
        users.Property(user => user.ProfileJson).HasColumnType("jsonb");
        users.Property(user => user.SeenNoticesJson).HasColumnType("jsonb");

        var sessions = model.Entity<UserSession>();
        sessions.ToTable("sessions", IdentitySchema);
        sessions.HasKey(session => session.Id);
        sessions.Property(session => session.Id).ValueGeneratedNever();
        sessions.Property(session => session.TokenHash).HasMaxLength(64);
        sessions.HasIndex(session => session.TokenHash).IsUnique();
        sessions.HasIndex(session => session.UserId);
        sessions.HasOne(session => session.User)
            .WithMany()
            .HasForeignKey(session => session.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var reports = model.Entity<AiReplyReport>();
        reports.ToTable("ai_reply_reports", IdentitySchema);
        reports.HasKey(row => row.Id);
        reports.Property(row => row.Id).ValueGeneratedNever();
        reports.HasIndex(row => new { row.ReviewedAt, row.CreatedAt });
        reports.HasIndex(row => row.ReporterId);
        reports.Property(row => row.ReviewedAt).IsConcurrencyToken();
        reports.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.ReporterId)
            .OnDelete(DeleteBehavior.SetNull);

        var deletions = model.Entity<AccountDeletion>();
        deletions.ToTable("account_deletions", IdentitySchema);
        deletions.HasKey(row => row.Id);
        deletions.Property(row => row.Id).ValueGeneratedNever();
        deletions.Property(row => row.SubjectHash).HasMaxLength(64);
        deletions.HasIndex(row => row.SubjectHash).IsUnique();
        deletions.HasIndex(row => row.UserId).IsUnique();
        deletions.HasIndex(row => row.DeletedAt);
        deletions.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        // HA-30: single production Anthropic key ciphertext in the admin/catalog schema.
        var hostedKey = model.Entity<HostedAiKey>();
        hostedKey.ToTable("hosted_ai_keys", CatalogSchema);
        hostedKey.HasKey(row => row.Id);
        hostedKey.Property(row => row.Id).ValueGeneratedNever();
        hostedKey.Property(row => row.Ciphertext).HasMaxLength(1024);
        hostedKey.Property(row => row.SetBy).HasMaxLength(320);
        hostedKey.Property(row => row.LastError).HasMaxLength(300);

        // Spec 24: hosted AI rate card, settings, credits ledger, vouchers and Play purchases.
        var rateCards = model.Entity<RateCardVersion>();
        rateCards.ToTable("rate_card_versions", CreditsSchema);
        rateCards.HasKey(row => row.Version);
        rateCards.Property(row => row.Version).ValueGeneratedNever();
        rateCards.Property(row => row.WebSearchUsd).HasPrecision(12, 6);
        rateCards.Property(row => row.Operator).HasMaxLength(320);
        rateCards.Property(row => row.Reason).HasMaxLength(500);
        rateCards.HasMany(row => row.Models).WithOne().HasForeignKey(row => row.RateCardVersion)
            .OnDelete(DeleteBehavior.Restrict);

        var rateModels = model.Entity<RateCardModel>();
        rateModels.ToTable("rate_card_models", CreditsSchema);
        rateModels.HasKey(row => new { row.RateCardVersion, row.ModelId });
        rateModels.Property(row => row.ModelId).HasMaxLength(100);
        rateModels.Property(row => row.Tier).HasMaxLength(16);
        rateModels.Property(row => row.InputUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.CacheWrite5mUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.CacheWrite1hUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.CacheReadUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.OutputUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.LongInputUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.LongCacheWrite5mUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.LongCacheWrite1hUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.LongCacheReadUsdPerMillion).HasPrecision(12, 6);
        rateModels.Property(row => row.LongOutputUsdPerMillion).HasPrecision(12, 6);

        var settingsVersions = model.Entity<HostedAiSettingsVersion>();
        settingsVersions.ToTable("settings_versions", CreditsSchema);
        settingsVersions.HasKey(row => row.Version);
        settingsVersions.Property(row => row.Version).ValueGeneratedNever();
        settingsVersions.Property(row => row.Operator).HasMaxLength(320);
        settingsVersions.Property(row => row.Reason).HasMaxLength(500);

        var accountsCredit = model.Entity<AccountCredit>();
        accountsCredit.ToTable("accounts_credit", CreditsSchema);
        accountsCredit.HasKey(row => row.UserId);
        accountsCredit.Property(row => row.UserId).ValueGeneratedNever();
        accountsCredit.Property(row => row.OverrideReason).HasMaxLength(500);
        accountsCredit.Property(row => row.AcceptedTermsVersion).HasMaxLength(32);
        accountsCredit.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var lots = model.Entity<CreditLot>();
        lots.ToTable("lots", CreditsSchema);
        lots.HasKey(row => row.Id);
        lots.Property(row => row.Id).ValueGeneratedNever();
        lots.Property(row => row.Source).HasMaxLength(32);
        lots.Property(row => row.SourceId).HasMaxLength(128);
        lots.HasIndex(row => new { row.UserId, row.ExpiresAt });
        lots.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        var ledger = model.Entity<CreditLedgerEntry>();
        ledger.ToTable("ledger_entries", CreditsSchema);
        ledger.HasKey(row => row.Id);
        ledger.Property(row => row.Id).ValueGeneratedNever();
        ledger.Property(row => row.Kind).HasMaxLength(32);
        ledger.Property(row => row.Direction).HasMaxLength(16);
        ledger.Property(row => row.SourceId).HasMaxLength(128);
        ledger.Property(row => row.Operator).HasMaxLength(320);
        ledger.Property(row => row.Reason).HasMaxLength(500);
        ledger.HasIndex(row => new { row.UserId, row.CreatedAt });
        ledger.HasIndex(row => row.RequestId);
        ledger.HasIndex(row => row.LotId);
        ledger.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        var aiRequests = model.Entity<HostedAiRequest>();
        aiRequests.ToTable("ai_requests", CreditsSchema);
        aiRequests.HasKey(row => row.Id);
        aiRequests.Property(row => row.Id).ValueGeneratedNever();
        aiRequests.Property(row => row.Purpose).HasMaxLength(64);
        aiRequests.Property(row => row.Model).HasMaxLength(100);
        aiRequests.Property(row => row.Status).HasMaxLength(32);
        aiRequests.Property(row => row.AnthropicRequestId).HasMaxLength(128);
        aiRequests.HasIndex(row => new { row.UserId, row.ClientRequestId }).IsUnique();
        aiRequests.HasIndex(row => new { row.UserId, row.StartedAt });
        aiRequests.HasIndex(row => new { row.Status, row.StartedAt });
        aiRequests.HasIndex(row => row.StartedAt);
        aiRequests.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var vouchers = model.Entity<CreditVoucher>();
        vouchers.ToTable("vouchers", CreditsSchema);
        vouchers.HasKey(row => row.Id);
        vouchers.Property(row => row.Id).ValueGeneratedNever();
        vouchers.Property(row => row.CodeHash).HasMaxLength(64);
        vouchers.HasIndex(row => row.CodeHash).IsUnique();
        vouchers.Property(row => row.CodeLast4).HasMaxLength(4);
        vouchers.Property(row => row.RevokedBy).HasMaxLength(320);
        vouchers.Property(row => row.RevokeReason).HasMaxLength(500);
        vouchers.Property(row => row.Note).HasMaxLength(500);
        vouchers.Property(row => row.AssignedEmail).HasMaxLength(254);
        vouchers.HasIndex(row => row.AssignedEmail);

        var redemptions = model.Entity<VoucherRedemption>();
        redemptions.ToTable("voucher_redemptions", CreditsSchema);
        redemptions.HasKey(row => row.Id);
        redemptions.Property(row => row.Id).ValueGeneratedNever();
        redemptions.HasIndex(row => new { row.VoucherId, row.UserId }).IsUnique();
        redemptions.HasIndex(row => new { row.UserId, row.RedeemedAt });
        redemptions.HasOne<CreditVoucher>().WithMany().HasForeignKey(row => row.VoucherId)
            .OnDelete(DeleteBehavior.Restrict);
        redemptions.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        // BL-50, BL-51: one row per purchase token (its hash is unique, BL-31); the order id is neither
        // required nor unique. The token is kept only as ciphertext while Google still has to be called (BL-38).
        var purchases = model.Entity<PlayPurchase>();
        purchases.ToTable("play_purchases", CreditsSchema);
        purchases.HasKey(row => row.Id);
        purchases.Property(row => row.Id).ValueGeneratedNever();
        purchases.Property(row => row.State).HasMaxLength(32);
        purchases.Property(row => row.RejectReason).HasMaxLength(32);
        purchases.Property(row => row.ProductId).HasMaxLength(64);
        purchases.Property(row => row.OrderId).HasMaxLength(128);
        purchases.HasIndex(row => row.OrderId);
        purchases.Property(row => row.TokenHash).HasMaxLength(64);
        purchases.HasIndex(row => row.TokenHash).IsUnique();
        purchases.Property(row => row.TokenCiphertext).HasMaxLength(8192);
        purchases.Property(row => row.RegionCode).HasMaxLength(8);
        purchases.Property(row => row.PriceAmount).HasPrecision(12, 6);
        purchases.Property(row => row.Currency).HasMaxLength(16);
        purchases.HasIndex(row => new { row.UserId, row.FirstSeenAt });
        purchases.HasIndex(row => new { row.State, row.NextAttemptAt });
        purchases.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        var adjustments = model.Entity<AdminAdjustment>();
        adjustments.ToTable("admin_adjustments", CreditsSchema);
        adjustments.HasKey(row => row.Id);
        adjustments.Property(row => row.Id).ValueGeneratedNever();
        adjustments.Property(row => row.Reason).HasMaxLength(500);
        adjustments.Property(row => row.Operator).HasMaxLength(320);
        adjustments.HasIndex(row => new { row.UserId, row.CreatedAt });
        adjustments.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.SetNull);

        var lookupCounts = model.Entity<AccountLookupCount>();
        lookupCounts.ToTable("barcode_lookup_counts", CreditsSchema);
        lookupCounts.HasKey(row => new { row.UserId, row.Day });
        lookupCounts.Property(row => row.SearchCount).HasDefaultValue(0);
        lookupCounts.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var pauseCounts = model.Entity<HostedAiPauseCount>();
        pauseCounts.ToTable("daily_pause_counts", CreditsSchema);
        pauseCounts.HasKey(row => new { row.Day, row.Reason });
        pauseCounts.Property(row => row.Reason).HasMaxLength(64);

        // PI-24: summarised Play Integrity verdicts only; never a token or request hash. Deleted with the account (PI-25).
        var integrityChecks = model.Entity<PlayIntegrityCheck>();
        integrityChecks.ToTable("integrity_checks", CreditsSchema);
        integrityChecks.HasKey(row => row.Id);
        integrityChecks.Property(row => row.Id).ValueGeneratedNever();
        integrityChecks.Property(row => row.Action).HasMaxLength(32);
        integrityChecks.Property(row => row.Outcome).HasMaxLength(32);
        integrityChecks.Property(row => row.ClientErrorCode).HasMaxLength(64);
        integrityChecks.Property(row => row.MalformedReason).HasMaxLength(32);
        integrityChecks.Property(row => row.AppRecognitionVerdict).HasMaxLength(64);
        integrityChecks.Property(row => row.DeviceRecognitionLabels).HasMaxLength(512);
        integrityChecks.Property(row => row.DeviceActivityLevel).HasMaxLength(64);
        integrityChecks.Property(row => row.AppLicensingVerdict).HasMaxLength(64);
        integrityChecks.Property(row => row.PurchaseTokenHash).HasMaxLength(64);
        integrityChecks.HasIndex(row => new { row.UserId, row.ReceivedAt });
        integrityChecks.HasIndex(row => row.ReceivedAt);
        integrityChecks.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        // PI-05: versioned Play Integrity admin settings.
        var integritySettings = model.Entity<PlayIntegritySettingsVersion>();
        integritySettings.ToTable("integrity_settings_versions", CreditsSchema);
        integritySettings.HasKey(row => row.Version);
        integritySettings.Property(row => row.Version).ValueGeneratedNever();
        integritySettings.Property(row => row.Mode).HasMaxLength(16);
        integritySettings.Property(row => row.Operator).HasMaxLength(320);
        integritySettings.Property(row => row.Reason).HasMaxLength(500);

        // BL-08: the stored account reference; deleted with the account (BL-52).
        var accountRefs = model.Entity<PlayAccountRef>();
        accountRefs.ToTable("play_account_refs", CreditsSchema);
        accountRefs.HasKey(row => row.UserId);
        accountRefs.Property(row => row.UserId).ValueGeneratedNever();
        accountRefs.Property(row => row.Reference).HasMaxLength(64);
        accountRefs.HasIndex(row => row.Reference).IsUnique();
        accountRefs.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        // BL-05, BL-60: versioned Play Billing admin settings.
        var billingSettings = model.Entity<PlayBillingSettingsVersion>();
        billingSettings.ToTable("play_billing_settings_versions", CreditsSchema);
        billingSettings.HasKey(row => row.Version);
        billingSettings.Property(row => row.Version).ValueGeneratedNever();
        billingSettings.Property(row => row.SellMode).HasMaxLength(16);
        billingSettings.Property(row => row.TesterEmails).HasMaxLength(64_000);
        billingSettings.Property(row => row.Operator).HasMaxLength(320);
        billingSettings.Property(row => row.Reason).HasMaxLength(500);

        // BL-06: versioned credit pack table, its own tables.
        var packVersions = model.Entity<PlayPackTableVersion>();
        packVersions.ToTable("play_pack_versions", CreditsSchema);
        packVersions.HasKey(row => row.Version);
        packVersions.Property(row => row.Version).ValueGeneratedNever();
        packVersions.Property(row => row.Operator).HasMaxLength(320);
        packVersions.Property(row => row.Reason).HasMaxLength(500);
        packVersions.HasMany(row => row.Packs).WithOne().HasForeignKey(row => row.PackTableVersion)
            .OnDelete(DeleteBehavior.Restrict);

        var packs = model.Entity<PlayPack>();
        packs.ToTable("play_packs", CreditsSchema);
        packs.HasKey(row => new { row.PackTableVersion, row.ProductId });
        packs.Property(row => row.ProductId).HasMaxLength(64);

        // BL-42, BL-44: notification queue and the voided poll's records, deleted after 30 days (BL-53).
        var events = model.Entity<PlayEvent>();
        events.ToTable("play_events", CreditsSchema);
        events.HasKey(row => row.Id);
        events.Property(row => row.Id).ValueGeneratedNever();
        events.Property(row => row.MessageId).HasMaxLength(160);
        events.HasIndex(row => row.MessageId).IsUnique();
        events.Property(row => row.Kind).HasMaxLength(32);
        events.Property(row => row.ProductId).HasMaxLength(64);
        events.Property(row => row.TokenHash).HasMaxLength(64);
        events.Property(row => row.TokenCiphertext).HasMaxLength(8192);
        events.Property(row => row.OrderId).HasMaxLength(128);
        events.Property(row => row.Detail).HasMaxLength(64);
        events.HasIndex(row => row.ReceivedAt);
        events.HasIndex(row => new { row.Kind, row.ReceivedAt });
        events.HasIndex(row => row.ProcessedAt);

        foreach (var entity in model.Model.GetEntityTypes().Where(entity => typeof(TrackedRow).IsAssignableFrom(entity.ClrType)))
        {
            model.Entity(entity.ClrType).Property(nameof(TrackedRow.CreatedBy)).HasMaxLength(320);
            model.Entity(entity.ClrType).Property(nameof(TrackedRow.UpdatedBy)).HasMaxLength(320);
        }

        if (Database.ProviderName == "Microsoft.EntityFrameworkCore.Sqlite")
        {
            var converter = new Microsoft.EntityFrameworkCore.Storage.ValueConversion.DateTimeOffsetToBinaryConverter();
            foreach (var entity in model.Model.GetEntityTypes())
                foreach (var property in entity.GetProperties())
                    if (property.ClrType == typeof(DateTimeOffset) || property.ClrType == typeof(DateTimeOffset?))
                        property.SetValueConverter(converter);
        }
    }
}

internal sealed class CatalogProduct : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public string? Barcode { get; init; }
    public required string Document { get; set; }
    public required string SearchName { get; set; }
    public required string SearchBrand { get; set; }
    public int Version { get; set; }
    public bool Retired { get; set; }
    public bool Served { get; set; }
}

internal sealed class CatalogRevision : TrackedRow
{
    public Guid ProductId { get; init; }
    public int Version { get; init; }
    public required string Document { get; init; }
    public bool Retired { get; init; }
}

internal sealed class CatalogDraft : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public required string Barcode { get; init; }
    public required string Document { get; init; }
    public string Channel { get; init; } = "android";
    public required string Action { get; init; }
    public int BaseVersion { get; init; }
    public Guid? SubmitterId { get; set; }
    public string? Operator { get; init; }
    public string? Reason { get; init; }
    public DateTimeOffset? ReviewedAt { get; set; }
    public string? Decision { get; set; }
}

internal sealed class CatalogDraftQuota : TrackedRow
{
    public Guid UserId { get; init; }
    public DateOnly Day { get; init; }
    public int Count { get; set; }
}

/// <summary>SC-12: one audit entry. <see cref="TrackedRow.CreatedBy"/> is the actor.</summary>
internal sealed class CatalogAudit : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public string? Barcode { get; init; }
    public required string Action { get; init; }
    public required string Channel { get; init; }
    public string? Reason { get; init; }
    public string? Before { get; init; }
    public string? After { get; init; }
}

internal sealed class AiReplyReport : TrackedRow
{
    public Guid Id { get; init; }
    public Guid? ReporterId { get; set; }
    public required string Reply { get; init; }
    public required string Reason { get; init; }
    public string? Comment { get; init; }
    public string? Model { get; init; }
    public string? PromptVersion { get; init; }
    public required string AppVersion { get; init; }
    public DateTimeOffset? ReviewedAt { get; set; }
    public string? ReviewNote { get; set; }
}

// GA-L3/7: deliberately not a TrackedRow; no account or operator identifiers survive deletion.
internal sealed class AccountDeletion
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid? UserId { get; set; }
    public required string SubjectHash { get; init; }
    public DateTimeOffset RequestedAt { get; init; }
    public DateTimeOffset? ReviewedAt { get; set; }
    public DateTimeOffset? DeletedAt { get; set; }
}

internal sealed class UserAccount : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public string GoogleSub { get; init; } = "";
    public string Email { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public string? PictureUrl { get; set; }
    public string? ProfileJson { get; set; }
    public string SeenNoticesJson { get; set; } = "[]";
    public int SignInCount { get; set; }
    public DateTimeOffset? WaitlistedAt { get; set; }
    public DateTimeOffset LastSeenAt { get; set; }
    public DateTimeOffset? DisabledAt { get; set; }
}

internal sealed class UserSession : TrackedRow
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public Guid UserId { get; init; }
    public UserAccount User { get; init; } = null!;
    public string TokenHash { get; init; } = "";
    public DateTimeOffset LastSeenAt { get; set; }
    public DateTimeOffset ExpiresAt { get; set; }
    public DateTimeOffset? RevokedAt { get; set; }
}

internal sealed class CatalogDesignTimeFactory : IDesignTimeDbContextFactory<CatalogDb>
{
    public CatalogDb CreateDbContext(string[] args)
    {
        var connection = Environment.GetEnvironmentVariable("ConnectionStrings__Catalog")
            ?? throw new InvalidOperationException("Configure ConnectionStrings__Catalog.");
        return new(new DbContextOptionsBuilder<CatalogDb>().UseNpgsql(connection).Options);
    }
}
