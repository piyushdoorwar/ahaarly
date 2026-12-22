using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations
{
    /// <inheritdoc />
    public partial class PlayIntegrityChecks : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "integrity_checks",
                schema: "credits",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    UserId = table.Column<Guid>(type: "uuid", nullable: false),
                    Action = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    RequestId = table.Column<Guid>(type: "uuid", nullable: true),
                    ReceivedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    Outcome = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    ClientErrorCode = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    MalformedReason = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: true),
                    AppWaitMs = table.Column<int>(type: "integer", nullable: true),
                    DecodeLatencyMs = table.Column<int>(type: "integer", nullable: true),
                    GoogleHttpStatus = table.Column<int>(type: "integer", nullable: true),
                    AppRecognitionVerdict = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    AppVersionCode = table.Column<long>(type: "bigint", nullable: true),
                    DeviceRecognitionLabels = table.Column<string>(type: "character varying(512)", maxLength: 512, nullable: true),
                    DeviceActivityLevel = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    AppLicensingVerdict = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                    TokenAgeMs = table.Column<long>(type: "bigint", nullable: true),
                    IsTestingResponse = table.Column<bool>(type: "boolean", nullable: false),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    CreatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false),
                    UpdatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    UpdatedBy = table.Column<string>(type: "character varying(320)", maxLength: 320, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_integrity_checks", x => x.Id);
                    table.ForeignKey(
                        name: "FK_integrity_checks_users_UserId",
                        column: x => x.UserId,
                        principalSchema: "identity",
                        principalTable: "users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "integrity_settings_versions",
                schema: "credits",
                columns: table => new
                {
                    Version = table.Column<int>(type: "integer", nullable: false),
                    Mode = table.Column<string>(type: "character varying(16)", maxLength: 16, nullable: false),
                    PerAccountDailyDecodes = table.Column<int>(type: "integer", nullable: false),
                    ServiceDailyDecodes = table.Column<int>(type: "integer", nullable: false),
                    AiWaitMs = table.Column<int>(type: "integer", nullable: false),
                    VoucherWaitMs = table.Column<int>(type: "integer", nullable: false),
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
                    table.PrimaryKey("PK_integrity_settings_versions", x => x.Version);
                });

            migrationBuilder.CreateIndex(
                name: "IX_integrity_checks_ReceivedAt",
                schema: "credits",
                table: "integrity_checks",
                column: "ReceivedAt");

            migrationBuilder.CreateIndex(
                name: "IX_integrity_checks_UserId_ReceivedAt",
                schema: "credits",
                table: "integrity_checks",
                columns: new[] { "UserId", "ReceivedAt" });
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "integrity_checks",
                schema: "credits");

            migrationBuilder.DropTable(
                name: "integrity_settings_versions",
                schema: "credits");
        }
    }
}
