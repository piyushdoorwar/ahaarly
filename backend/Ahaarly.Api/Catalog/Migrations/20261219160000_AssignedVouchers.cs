using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class AssignedVouchers : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "AssignedEmail",
                schema: "credits",
                table: "vouchers",
                type: "character varying(254)",
                maxLength: 254,
                nullable: true);

            migrationBuilder.CreateIndex(
                name: "IX_vouchers_AssignedEmail",
                schema: "credits",
                table: "vouchers",
                column: "AssignedEmail");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_vouchers_AssignedEmail",
                schema: "credits",
                table: "vouchers");

            migrationBuilder.DropColumn(
                name: "AssignedEmail",
                schema: "credits",
                table: "vouchers");
        }
    }
}
