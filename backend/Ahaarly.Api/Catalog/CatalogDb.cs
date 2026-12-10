using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Design;

namespace Ahaarly.Api.Catalog;

internal sealed class CatalogDb(DbContextOptions<CatalogDb> options) : DbContext(options)
{
    internal DbSet<CatalogProduct> Products => Set<CatalogProduct>();
    internal DbSet<CatalogRevision> Revisions => Set<CatalogRevision>();
    internal DbSet<CatalogDraft> Drafts => Set<CatalogDraft>();
    internal DbSet<CatalogAudit> Audit => Set<CatalogAudit>();
    internal DbSet<UserAccount> Users => Set<UserAccount>();
    internal DbSet<UserSession> Sessions => Set<UserSession>();

    protected override void OnModelCreating(ModelBuilder model)
    {
        var products = model.Entity<CatalogProduct>();
        products.ToTable("catalog_products");
        products.HasKey(row => row.Barcode);
        products.Property(row => row.Barcode).HasMaxLength(14);
        products.Property(row => row.Document).HasColumnType("jsonb");
        products.Property(row => row.Version).IsConcurrencyToken();
        products.Property(row => row.Served).IsConcurrencyToken();
        products.HasIndex(row => new { row.UpdatedAt, row.Barcode });

        var revisions = model.Entity<CatalogRevision>();
        revisions.ToTable("catalog_revisions");
        revisions.HasKey(row => new { row.Barcode, row.Version });
        revisions.Property(row => row.Document).HasColumnType("jsonb");
        revisions.HasOne<CatalogProduct>().WithMany().HasForeignKey(row => row.Barcode)
            .OnDelete(DeleteBehavior.Cascade);

        var drafts = model.Entity<CatalogDraft>();
        drafts.ToTable("catalog_drafts");
        drafts.HasKey(row => row.Id);
        drafts.Property(row => row.Document).HasColumnType("jsonb");
        drafts.Property(row => row.Channel).HasDefaultValue("android");
        drafts.HasIndex(row => new { row.Barcode, row.ReviewedAt });
        drafts.HasIndex(row => new { row.ReviewedAt, row.CreatedAt });
        drafts.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.SubmitterId)
            .OnDelete(DeleteBehavior.SetNull);

        var audit = model.Entity<CatalogAudit>();
        audit.ToTable("catalog_audit");
        audit.HasKey(row => row.Id);
        audit.HasIndex(row => new { row.Barcode, row.At });
        audit.Property(row => row.Before).HasColumnType("jsonb");
        audit.Property(row => row.After).HasColumnType("jsonb");

        var quota = model.Entity<CatalogDraftQuota>();
        quota.ToTable("catalog_draft_quota");
        quota.HasKey(row => new { row.UserId, row.Day });
        quota.HasOne<UserAccount>().WithMany().HasForeignKey(row => row.UserId)
            .OnDelete(DeleteBehavior.Cascade);

        var users = model.Entity<UserAccount>();
        users.ToTable("users");
        users.HasKey(user => user.Id);
        users.Property(user => user.GoogleSub).HasMaxLength(128);
        users.HasIndex(user => user.GoogleSub).IsUnique();
        users.Property(user => user.Email).HasMaxLength(320);
        users.HasIndex(user => user.Email);
        users.Property(user => user.DisplayName).HasMaxLength(200);
        users.Property(user => user.PictureUrl).HasMaxLength(1024);
        users.Property(user => user.ProfileJson).HasColumnType("jsonb");
        users.Property(user => user.SeenNoticesJson).HasColumnType("jsonb");

        var sessions = model.Entity<UserSession>();
        sessions.ToTable("user_sessions");
        sessions.HasKey(session => session.Id);
        sessions.Property(session => session.TokenHash).HasMaxLength(64);
        sessions.HasIndex(session => session.TokenHash).IsUnique();
        sessions.HasIndex(session => session.UserId);
        sessions.HasOne(session => session.User)
            .WithMany()
            .HasForeignKey(session => session.UserId)
            .OnDelete(DeleteBehavior.Cascade);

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

internal sealed class CatalogProduct
{
    public required string Barcode { get; init; }
    public required string Document { get; set; }
    public required string SearchName { get; set; }
    public required string SearchBrand { get; set; }
    public int Version { get; set; }
    public DateTimeOffset UpdatedAt { get; set; }
    public bool Retired { get; set; }
    public bool Served { get; set; }
}

internal sealed class CatalogRevision
{
    public required string Barcode { get; init; }
    public int Version { get; init; }
    public required string Document { get; init; }
    public DateTimeOffset UpdatedAt { get; init; }
    public bool Retired { get; init; }
}

internal sealed class CatalogDraft
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public required string Barcode { get; init; }
    public required string Document { get; init; }
    public string Channel { get; init; } = "android";
    public required string Action { get; init; }
    public int BaseVersion { get; init; }
    public Guid? SubmitterId { get; set; }
    public string? Operator { get; init; }
    public string? Reason { get; init; }
    public DateTimeOffset CreatedAt { get; init; }
    public DateTimeOffset? ReviewedAt { get; set; }
    public string? Decision { get; set; }
}

internal sealed class CatalogDraftQuota
{
    public Guid UserId { get; init; }
    public DateOnly Day { get; init; }
    public int Count { get; set; }
}

internal sealed class CatalogAudit
{
    public Guid Id { get; init; } = Guid.NewGuid();
    public string? Barcode { get; init; }
    public required string Actor { get; init; }
    public required string Action { get; init; }
    public required string Channel { get; init; }
    public string? Reason { get; init; }
    public string? Before { get; init; }
    public string? After { get; init; }
    public DateTimeOffset At { get; init; }
}

internal sealed class UserAccount
{
    public Guid Id { get; init; }
    public string GoogleSub { get; init; } = "";
    public string Email { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public string? PictureUrl { get; set; }
    public string? ProfileJson { get; set; }
    public string SeenNoticesJson { get; set; } = "[]";
    public int SignInCount { get; set; }
    public DateTimeOffset CreatedAt { get; init; }
    public DateTimeOffset LastSeenAt { get; set; }
    public DateTimeOffset? DisabledAt { get; set; }
}

internal sealed class UserSession
{
    public Guid Id { get; init; }
    public Guid UserId { get; init; }
    public UserAccount User { get; init; } = null!;
    public string TokenHash { get; init; } = "";
    public DateTimeOffset CreatedAt { get; init; }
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
