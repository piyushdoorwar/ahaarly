using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Design;

namespace Ahaarly.Api.Catalog;

internal sealed class CatalogDb(DbContextOptions<CatalogDb> options) : DbContext(options)
{
    internal DbSet<ProductEntry> Products => Set<ProductEntry>();

    protected override void OnModelCreating(ModelBuilder model)
    {
        var products = model.Entity<ProductEntry>();
        products.ToTable("products");
        products.HasKey(product => product.Barcode);
        products.Property(product => product.Barcode).HasMaxLength(14);
        products.Property(product => product.Document).HasColumnType("jsonb");
    }
}

internal sealed class ProductEntry
{
    public string Barcode { get; init; } = "";
    public string? Document { get; set; }
    public DateTimeOffset? CheckedAt { get; set; }
    public DateTimeOffset NextCheckAt { get; set; }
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
