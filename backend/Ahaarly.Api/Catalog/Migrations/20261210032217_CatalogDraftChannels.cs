using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class CatalogDraftChannels : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "Channel",
                table: "catalog_drafts",
                type: "text",
                nullable: false,
                defaultValue: "android");
            migrationBuilder.Sql("""
                UPDATE catalog_drafts SET "Channel" = 'via_mcp'
                WHERE "Operator" IS NOT NULL AND "SubmitterId" IS NULL AND "ReviewedAt" IS NULL
                """);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "Channel",
                table: "catalog_drafts");
        }
    }
}
