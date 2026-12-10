using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ahaarly.Api.Catalog.Migrations;

public partial class AiReplyReports : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder) => migrationBuilder.Sql("""
        CREATE TABLE identity.ai_reply_reports (
            "Id" uuid PRIMARY KEY,
            "ReporterId" uuid REFERENCES identity.users ("Id") ON DELETE SET NULL,
            "Reply" text NOT NULL,
            "Reason" text NOT NULL,
            "Comment" text,
            "Model" text,
            "PromptVersion" text,
            "AppVersion" text NOT NULL,
            "ReviewedAt" timestamp with time zone,
            "ReviewNote" text,
            "CreatedAt" timestamp with time zone NOT NULL,
            "CreatedBy" character varying(320) NOT NULL,
            "UpdatedAt" timestamp with time zone NOT NULL,
            "UpdatedBy" character varying(320) NOT NULL
        );
        CREATE INDEX "IX_ai_reply_reports_ReporterId" ON identity.ai_reply_reports ("ReporterId");
        CREATE INDEX "IX_ai_reply_reports_ReviewedAt_CreatedAt" ON identity.ai_reply_reports ("ReviewedAt", "CreatedAt");
        """);

    protected override void Down(MigrationBuilder migrationBuilder) =>
        migrationBuilder.DropTable("ai_reply_reports", "identity");
}
