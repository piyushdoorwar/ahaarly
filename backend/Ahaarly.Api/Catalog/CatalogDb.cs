using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Design;

namespace Ahaarly.Api.Catalog;

internal sealed class CatalogDb(DbContextOptions<CatalogDb> options) : DbContext(options)
{
    internal DbSet<ProductEntry> Products => Set<ProductEntry>();
    internal DbSet<UserAccount> Users => Set<UserAccount>();
    internal DbSet<UserSession> Sessions => Set<UserSession>();

    protected override void OnModelCreating(ModelBuilder model)
    {
        var products = model.Entity<ProductEntry>();
        products.ToTable("products");
        products.HasKey(product => product.Barcode);
        products.Property(product => product.Barcode).HasMaxLength(14);
        products.Property(product => product.Document).HasColumnType("jsonb");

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

internal sealed class ProductEntry
{
    public string Barcode { get; init; } = "";
    public string? Document { get; set; }
    public DateTimeOffset? CheckedAt { get; set; }
    public DateTimeOffset NextCheckAt { get; set; }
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
