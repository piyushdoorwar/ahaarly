using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class DatabaseSchemas : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_user_sessions_users_UserId",
                table: "user_sessions");

            migrationBuilder.DropPrimaryKey(
                name: "PK_user_sessions",
                table: "user_sessions");

            // PB-01..PB-03 replaced by SC-14: the Open Food Facts cache cannot seed the catalog.
            migrationBuilder.DropTable(
                name: "products");

            migrationBuilder.EnsureSchema(
                name: "catalog");

            migrationBuilder.EnsureSchema(
                name: "identity");

            // PB-13: database.sh only runs on a new volume, so the live database gets the
            // application role's table rights for the new schemas here.
            migrationBuilder.Sql("""
                DO $$
                BEGIN
                    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'catalog_app') THEN
                        GRANT USAGE ON SCHEMA catalog, identity TO catalog_app;
                        ALTER DEFAULT PRIVILEGES IN SCHEMA catalog, identity
                            GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO catalog_app;
                        ALTER DEFAULT PRIVILEGES IN SCHEMA catalog, identity
                            GRANT USAGE, SELECT ON SEQUENCES TO catalog_app;
                    END IF;
                END $$;
                """);

            migrationBuilder.RenameTable(
                name: "users",
                newName: "users",
                newSchema: "identity");

            migrationBuilder.RenameTable(
                name: "user_sessions",
                newName: "sessions",
                newSchema: "identity");

            migrationBuilder.RenameIndex(
                name: "IX_user_sessions_UserId",
                schema: "identity",
                table: "sessions",
                newName: "IX_sessions_UserId");

            migrationBuilder.RenameIndex(
                name: "IX_user_sessions_TokenHash",
                schema: "identity",
                table: "sessions",
                newName: "IX_sessions_TokenHash");

            migrationBuilder.AddColumn<string>(
                name: "CreatedBy",
                schema: "identity",
                table: "users",
                type: "character varying(320)",
                maxLength: 320,
                nullable: false,
                defaultValue: "system");

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "UpdatedAt",
                schema: "identity",
                table: "users",
                type: "timestamp with time zone",
                nullable: false,
                defaultValue: new DateTimeOffset(new DateTime(1, 1, 1, 0, 0, 0, 0, DateTimeKind.Unspecified), new TimeSpan(0, 0, 0, 0, 0)));

            migrationBuilder.AddColumn<string>(
                name: "UpdatedBy",
                schema: "identity",
                table: "users",
                type: "character varying(320)",
                maxLength: 320,
                nullable: false,
                defaultValue: "system");

            migrationBuilder.AddColumn<string>(
                name: "CreatedBy",
                schema: "identity",
                table: "sessions",
                type: "character varying(320)",
                maxLength: 320,
                nullable: false,
                defaultValue: "system");

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "UpdatedAt",
                schema: "identity",
                table: "sessions",
                type: "timestamp with time zone",
                nullable: false,
                defaultValue: new DateTimeOffset(new DateTime(1, 1, 1, 0, 0, 0, 0, DateTimeKind.Unspecified), new TimeSpan(0, 0, 0, 0, 0)));

            migrationBuilder.AddColumn<string>(
                name: "UpdatedBy",
                schema: "identity",
                table: "sessions",
                type: "character varying(320)",
                maxLength: 320,
                nullable: false,
                defaultValue: "system");

            // PB-16: existing rows keep their data; their metadata comes from their own times.
            migrationBuilder.Sql("""
                UPDATE identity.users SET "UpdatedAt" = "LastSeenAt";
                UPDATE identity.sessions SET "UpdatedAt" = "LastSeenAt";
                ALTER TABLE identity.users ALTER COLUMN "CreatedBy" DROP DEFAULT,
                    ALTER COLUMN "UpdatedAt" DROP DEFAULT, ALTER COLUMN "UpdatedBy" DROP DEFAULT;
                ALTER TABLE identity.sessions ALTER COLUMN "CreatedBy" DROP DEFAULT,
                    ALTER COLUMN "UpdatedAt" DROP DEFAULT, ALTER COLUMN "UpdatedBy" DROP DEFAULT;
                """);

            migrationBuilder.AddPrimaryKey(
                name: "PK_sessions",
                schema: "identity",
                table: "sessions",
                column: "Id");

            migrationBuilder.CreateTable(
                name: "audit_entries",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    Barcode = table.Column<string>(type: "text", nullable: true),
                    Action = table.Column<string>(type: "text", nullable: false),
                    Channel = table.Column<string>(type: "text", nullable: false),
                    Reason = table.Column<string>(type: "text", nullable: true),
                    Before = table.Column<string>(type: "jsonb", nullable: true),
                    After = table.Column<string>(type: "jsonb", nullable: true),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_audit_entries", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "draft_quotas",
                schema: "catalog",
                columns: table => new
                {
                    UserId = table.Column<Guid>(type: "uuid", nullable: false),
                    Day = table.Column<DateOnly>(type: "date", nullable: false),
                    Count = table.Column<int>(type: "integer", nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_draft_quotas", x => new { x.UserId, x.Day });
                    table.ForeignKey(
                        name: "FK_draft_quotas_users_UserId",
                        column: x => x.UserId,
                        principalSchema: "identity",
                        principalTable: "users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "drafts",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    Barcode = table.Column<string>(type: "text", nullable: false),
                    Document = table.Column<string>(type: "jsonb", nullable: false),
                    Channel = table.Column<string>(type: "text", nullable: false, defaultValue: "android"),
                    Action = table.Column<string>(type: "text", nullable: false),
                    BaseVersion = table.Column<int>(type: "integer", nullable: false),
                    SubmitterId = table.Column<Guid>(type: "uuid", nullable: true),
                    Operator = table.Column<string>(type: "text", nullable: true),
                    Reason = table.Column<string>(type: "text", nullable: true),
                    ReviewedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    Decision = table.Column<string>(type: "text", nullable: true),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_drafts", x => x.Id);
                    table.ForeignKey(
                        name: "FK_drafts_users_SubmitterId",
                        column: x => x.SubmitterId,
                        principalSchema: "identity",
                        principalTable: "users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.SetNull);
                });

            migrationBuilder.CreateTable(
                name: "products",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    Barcode = table.Column<string>(type: "character varying(14)", maxLength: 14, nullable: true),
                    Document = table.Column<string>(type: "jsonb", nullable: false),
                    SearchName = table.Column<string>(type: "text", nullable: false),
                    SearchBrand = table.Column<string>(type: "text", nullable: false),
                    Version = table.Column<int>(type: "integer", nullable: false),
                    Retired = table.Column<bool>(type: "boolean", nullable: false),
                    Served = table.Column<bool>(type: "boolean", nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_products", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "revisions",
                schema: "catalog",
                columns: table => new
                {
                    ProductId = table.Column<Guid>(type: "uuid", nullable: false),
                    Version = table.Column<int>(type: "integer", nullable: false),
                    Document = table.Column<string>(type: "jsonb", nullable: false),
                    Retired = table.Column<bool>(type: "boolean", nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_revisions", x => new { x.ProductId, x.Version });
                    table.ForeignKey(
                        name: "FK_revisions_products_ProductId",
                        column: x => x.ProductId,
                        principalSchema: "catalog",
                        principalTable: "products",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateIndex(
                name: "IX_audit_entries_Barcode_CreatedAt",
                schema: "catalog",
                table: "audit_entries",
                columns: new[] { "Barcode", "CreatedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_drafts_Barcode_ReviewedAt",
                schema: "catalog",
                table: "drafts",
                columns: new[] { "Barcode", "ReviewedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_drafts_ReviewedAt_CreatedAt",
                schema: "catalog",
                table: "drafts",
                columns: new[] { "ReviewedAt", "CreatedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_drafts_SubmitterId",
                schema: "catalog",
                table: "drafts",
                column: "SubmitterId");

            migrationBuilder.CreateIndex(
                name: "IX_products_Barcode",
                schema: "catalog",
                table: "products",
                column: "Barcode",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_products_UpdatedAt_Barcode",
                schema: "catalog",
                table: "products",
                columns: new[] { "UpdatedAt", "Barcode" });

            migrationBuilder.AddForeignKey(
                name: "FK_sessions_users_UserId",
                schema: "identity",
                table: "sessions",
                column: "UserId",
                principalSchema: "identity",
                principalTable: "users",
                principalColumn: "Id",
                onDelete: ReferentialAction.Cascade);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_sessions_users_UserId",
                schema: "identity",
                table: "sessions");

            migrationBuilder.DropTable(
                name: "audit_entries",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "draft_quotas",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "drafts",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "revisions",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "products",
                schema: "catalog");

            migrationBuilder.DropPrimaryKey(
                name: "PK_sessions",
                schema: "identity",
                table: "sessions");

            migrationBuilder.DropColumn(
                name: "CreatedBy",
                schema: "identity",
                table: "users");

            migrationBuilder.DropColumn(
                name: "UpdatedAt",
                schema: "identity",
                table: "users");

            migrationBuilder.DropColumn(
                name: "UpdatedBy",
                schema: "identity",
                table: "users");

            migrationBuilder.DropColumn(
                name: "CreatedBy",
                schema: "identity",
                table: "sessions");

            migrationBuilder.DropColumn(
                name: "UpdatedAt",
                schema: "identity",
                table: "sessions");

            migrationBuilder.DropColumn(
                name: "UpdatedBy",
                schema: "identity",
                table: "sessions");

            migrationBuilder.RenameTable(
                name: "users",
                schema: "identity",
                newName: "users");

            migrationBuilder.RenameTable(
                name: "sessions",
                schema: "identity",
                newName: "user_sessions");

            migrationBuilder.RenameIndex(
                name: "IX_sessions_UserId",
                table: "user_sessions",
                newName: "IX_user_sessions_UserId");

            migrationBuilder.RenameIndex(
                name: "IX_sessions_TokenHash",
                table: "user_sessions",
                newName: "IX_user_sessions_TokenHash");

            migrationBuilder.AddPrimaryKey(
                name: "PK_user_sessions",
                table: "user_sessions",
                column: "Id");

            migrationBuilder.AddForeignKey(
                name: "FK_user_sessions_users_UserId",
                table: "user_sessions",
                column: "UserId",
                principalTable: "users",
                principalColumn: "Id",
                onDelete: ReferentialAction.Cascade);

            migrationBuilder.CreateTable(
                name: "products",
                columns: table => new
                {
                    Barcode = table.Column<string>(type: "character varying(14)", maxLength: 14, nullable: false),
                    CheckedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    Document = table.Column<string>(type: "jsonb", nullable: true),
                    NextCheckAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_products", x => x.Barcode);
                });
        }
    }
}
