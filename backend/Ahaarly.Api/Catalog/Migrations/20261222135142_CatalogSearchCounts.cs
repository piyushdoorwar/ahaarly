using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class CatalogSearchCounts : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<int>(
                name: "SearchCount",
                schema: "credits",
                table: "barcode_lookup_counts",
                type: "integer",
                nullable: false,
                defaultValue: 0);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "SearchCount",
                schema: "credits",
                table: "barcode_lookup_counts");
        }
    }
}
