using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    public partial class AccountWaitlist : Migration
    {
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // Null means admitted; all existing accounts remain admitted.
            migrationBuilder.AddColumn<DateTimeOffset>(name: "WaitlistedAt", schema: "identity",
                table: "users", type: "timestamp with time zone", nullable: true);
            migrationBuilder.CreateIndex(name: "IX_users_WaitlistedAt_Id", schema: "identity",
                table: "users", columns: new[] { "WaitlistedAt", "Id" });
        }

        protected override void Down(MigrationBuilder migrationBuilder)
        {
            // Downgrading would otherwise admit queued accounts without consent.
            migrationBuilder.Sql("""
                DO $$ BEGIN
                    IF EXISTS (SELECT 1 FROM identity.users WHERE "WaitlistedAt" IS NOT NULL) THEN
                        RAISE EXCEPTION 'Cannot remove waitlist while accounts are waiting';
                    END IF;
                END $$;
                """);
            migrationBuilder.DropIndex(name: "IX_users_WaitlistedAt_Id", schema: "identity", table: "users");
            migrationBuilder.DropColumn(name: "WaitlistedAt", schema: "identity", table: "users");
        }
    }
}
