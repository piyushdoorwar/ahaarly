using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations;

public partial class AccountDeletionLifecycle : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "account_deletions", schema: "identity",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                UserId = table.Column<Guid>(type: "uuid", nullable: true),
                SubjectHash = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: false),
                RequestedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                ReviewedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                DeletedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
            },
            constraints: table =>
            {
                table.PrimaryKey("PK_account_deletions", row => row.Id);
                table.ForeignKey("FK_account_deletions_users_UserId", row => row.UserId,
                    principalSchema: "identity", principalTable: "users", principalColumn: "Id",
                    onDelete: ReferentialAction.SetNull);
            });
        migrationBuilder.CreateIndex("IX_account_deletions_SubjectHash", "account_deletions", "SubjectHash", schema: "identity", unique: true);
        migrationBuilder.CreateIndex("IX_account_deletions_UserId", "account_deletions", "UserId", schema: "identity", unique: true);
        migrationBuilder.CreateIndex("IX_account_deletions_DeletedAt", "account_deletions", "DeletedAt", schema: "identity");
    }

    protected override void Down(MigrationBuilder migrationBuilder) =>
        migrationBuilder.DropTable("account_deletions", "identity");
}
