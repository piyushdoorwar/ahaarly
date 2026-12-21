using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class PlayBilling : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_play_purchases_OrderId",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.RenameColumn(
                name: "PurchasedAt",
                schema: "credits",
                table: "play_purchases",
                newName: "FirstSeenAt");

            migrationBuilder.RenameIndex(
                name: "IX_play_purchases_UserId_PurchasedAt",
                schema: "credits",
                table: "play_purchases",
                newName: "IX_play_purchases_UserId_FirstSeenAt");

            migrationBuilder.AlterColumn<decimal>(
                name: "PriceAmount",
                schema: "credits",
                table: "play_purchases",
                type: "numeric(12,6)",
                precision: 12,
                scale: 6,
                nullable: true,
                oldClrType: typeof(decimal),
                oldType: "numeric(12,6)",
                oldPrecision: 12,
                oldScale: 6);

            migrationBuilder.AlterColumn<string>(
                name: "OrderId",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(128)",
                maxLength: 128,
                nullable: true,
                oldClrType: typeof(string),
                oldType: "character varying(128)",
                oldMaxLength: 128);

            migrationBuilder.AlterColumn<string>(
                name: "Currency",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(16)",
                maxLength: 16,
                nullable: true,
                oldClrType: typeof(string),
                oldType: "character varying(16)",
                oldMaxLength: 16);

            migrationBuilder.AddColumn<int>(
                name: "Attempts",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: false,
                defaultValue: 0);

            migrationBuilder.AddColumn<long>(
                name: "ClawedBackMicro",
                schema: "credits",
                table: "play_purchases",
                type: "bigint",
                nullable: false,
                defaultValue: 0L);

            migrationBuilder.AddColumn<long>(
                name: "CreditsGrantedMicro",
                schema: "credits",
                table: "play_purchases",
                type: "bigint",
                nullable: true);

            migrationBuilder.AddColumn<long>(
                name: "DebtAddedMicro",
                schema: "credits",
                table: "play_purchases",
                type: "bigint",
                nullable: false,
                defaultValue: 0L);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "GrantedAt",
                schema: "credits",
                table: "play_purchases",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "IsTestPurchase",
                schema: "credits",
                table: "play_purchases",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "LastGoogleAt",
                schema: "credits",
                table: "play_purchases",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "LastGoogleStatus",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: true);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "NextAttemptAt",
                schema: "credits",
                table: "play_purchases",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "PurchaseCompletedAt",
                schema: "credits",
                table: "play_purchases",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "Quantity",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: false,
                defaultValue: 0);

            migrationBuilder.AddColumn<string>(
                name: "RegionCode",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(8)",
                maxLength: 8, nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "RejectReason",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(32)",
                maxLength: 32, nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "State",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(32)",
                maxLength: 32, nullable: false,
                defaultValue: "");

            migrationBuilder.AddColumn<byte[]>(
                name: "TokenCiphertext",
                schema: "credits",
                table: "play_purchases",
                type: "bytea",
                maxLength: 8192, nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "VoidedQuantity",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "VoidedReason",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: true);

            migrationBuilder.AddColumn<int>(
                name: "VoidedSource",
                schema: "credits",
                table: "play_purchases",
                type: "integer",
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "PurchaseTokenHash",
                schema: "credits",
                table: "integrity_checks",
                type: "character varying(64)",
                maxLength: 64,
                nullable: true);

            migrationBuilder.CreateTable(
                name: "play_account_refs",
                schema: "credits",
                columns: table => new
                {
                    UserId = table.Column<Guid>(type: "uuid", nullable: false),
                    Reference = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_play_account_refs", x => x.UserId);
                    table.ForeignKey(
                        name: "FK_play_account_refs_users_UserId",
                        column: x => x.UserId,
                        principalSchema: "identity",
                        principalTable: "users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "play_billing_settings_versions",
                schema: "credits",
                columns: table => new
                {
                    Version = table.Column<int>(type: "integer", nullable: false),
                    SellMode = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    TesterEmails = table.Column<string>(type: "character varying(64000)", maxLength: 64000, nullable: false),
                    PurchaseWaitMs = table.Column<int>(type: "integer", nullable: false),
                    EffectiveAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    Operator = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    Reason = table.Column<string>(type: "character varying(500)", maxLength: 500, nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_play_billing_settings_versions", x => x.Version);
                });

            migrationBuilder.CreateTable(
                name: "play_events",
                schema: "credits",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    MessageId = table.Column<string>(type: "character varying(160)", maxLength: 160, nullable: false),
                    Kind = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    NotificationType = table.Column<int>(type: "integer", nullable: true),
                    ProductId = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    TokenHash = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    TokenCiphertext = table.Column<byte[]>(type: "bytea", maxLength: 8192, nullable: true),
                    OrderId = table.Column<string>(type: "character varying(128)", maxLength: 128, nullable: true),
                    ProductType = table.Column<int>(type: "integer", nullable: true),
                    RefundType = table.Column<int>(type: "integer", nullable: true),
                    Detail = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    ReceivedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    ProcessedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    Attempts = table.Column<int>(type: "integer", nullable: false),
                    NextAttemptAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_play_events", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "play_pack_versions",
                schema: "credits",
                columns: table => new
                {
                    Version = table.Column<int>(type: "integer", nullable: false),
                    EffectiveAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    Operator = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    Reason = table.Column<string>(type: "character varying(500)", maxLength: 500, nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_play_pack_versions", x => x.Version);
                });

            migrationBuilder.CreateTable(
                name: "play_packs",
                schema: "credits",
                columns: table => new
                {
                    PackTableVersion = table.Column<int>(type: "integer", nullable: false),
                    ProductId = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: false),
                    Position = table.Column<int>(type: "integer", nullable: false),
                    Credits = table.Column<int>(type: "integer", nullable: false),
                    ValidityDays = table.Column<int>(type: "integer", nullable: false),
                    Active = table.Column<bool>(type: "boolean", nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_play_packs", x => new { x.PackTableVersion, x.ProductId });
                    table.ForeignKey(
                        name: "FK_play_packs_play_pack_versions_PackTableVersion",
                        column: x => x.PackTableVersion,
                        principalSchema: "credits",
                        principalTable: "play_pack_versions",
                        principalColumn: "Version",
                        onDelete: ReferentialAction.Restrict);
                });

            migrationBuilder.CreateIndex(
                name: "IX_play_purchases_OrderId",
                schema: "credits",
                table: "play_purchases",
                column: "OrderId");

            migrationBuilder.CreateIndex(
                name: "IX_play_purchases_State_NextAttemptAt",
                schema: "credits",
                table: "play_purchases",
                columns: new[] { "State", "NextAttemptAt" });

            migrationBuilder.CreateIndex(
                name: "IX_play_account_refs_Reference",
                schema: "credits",
                table: "play_account_refs",
                column: "Reference",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_play_events_Kind_ReceivedAt",
                schema: "credits",
                table: "play_events",
                columns: new[] { "Kind", "ReceivedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_play_events_MessageId",
                schema: "credits",
                table: "play_events",
                column: "MessageId",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_play_events_ProcessedAt",
                schema: "credits",
                table: "play_events",
                column: "ProcessedAt");

            migrationBuilder.CreateIndex(
                name: "IX_play_events_ReceivedAt",
                schema: "credits",
                table: "play_events",
                column: "ReceivedAt");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "play_account_refs",
                schema: "credits");

            migrationBuilder.DropTable(
                name: "play_billing_settings_versions",
                schema: "credits");

            migrationBuilder.DropTable(
                name: "play_events",
                schema: "credits");

            migrationBuilder.DropTable(
                name: "play_packs",
                schema: "credits");

            migrationBuilder.DropTable(
                name: "play_pack_versions",
                schema: "credits");

            migrationBuilder.DropIndex(
                name: "IX_play_purchases_OrderId",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropIndex(
                name: "IX_play_purchases_State_NextAttemptAt",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "PurchaseTokenHash",
                schema: "credits",
                table: "integrity_checks");

            migrationBuilder.DropColumn(
                name: "Attempts",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "ClawedBackMicro",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "CreditsGrantedMicro",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "DebtAddedMicro",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "GrantedAt",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "IsTestPurchase",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "LastGoogleAt",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "LastGoogleStatus",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "NextAttemptAt",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "PurchaseCompletedAt",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "Quantity",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "RegionCode",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "RejectReason",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "State",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "TokenCiphertext",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "VoidedQuantity",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "VoidedReason",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.DropColumn(
                name: "VoidedSource",
                schema: "credits",
                table: "play_purchases");

            migrationBuilder.RenameColumn(
                name: "FirstSeenAt",
                schema: "credits",
                table: "play_purchases",
                newName: "PurchasedAt");

            migrationBuilder.RenameIndex(
                name: "IX_play_purchases_UserId_FirstSeenAt",
                schema: "credits",
                table: "play_purchases",
                newName: "IX_play_purchases_UserId_PurchasedAt");

            migrationBuilder.AlterColumn<decimal>(
                name: "PriceAmount",
                schema: "credits",
                table: "play_purchases",
                type: "numeric(12,6)",
                precision: 12,
                scale: 6,
                nullable: false,
                defaultValue: 0m,
                oldClrType: typeof(decimal),
                oldType: "numeric(12,6)",
                oldPrecision: 12,
                oldScale: 6,
                oldNullable: true);

            migrationBuilder.AlterColumn<string>(
                name: "OrderId",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(128)",
                maxLength: 128,
                nullable: false,
                defaultValue: "",
                oldClrType: typeof(string),
                oldType: "character varying(128)",
                oldMaxLength: 128,
                oldNullable: true);

            migrationBuilder.AlterColumn<string>(
                name: "Currency",
                schema: "credits",
                table: "play_purchases",
                type: "character varying(16)",
                maxLength: 16,
                nullable: false,
                defaultValue: "",
                oldClrType: typeof(string),
                oldType: "character varying(16)",
                oldMaxLength: 16,
                oldNullable: true);

            migrationBuilder.CreateIndex(
                name: "IX_play_purchases_OrderId",
                schema: "credits",
                table: "play_purchases",
                column: "OrderId",
                unique: true);
        }
    }
}
