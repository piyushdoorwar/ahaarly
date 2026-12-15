using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Ahaarly.Api.Learning;

// Review-only connection guard. No registration, migration or activation.
// Keep the checked connection open for the lifetime of the scoped review context.
internal static class LearningReviewerConnection
{
    internal static async Task<bool> CanReviewAsync(LearningDraftDb db, CancellationToken ct)
    {
        // Existing isolated SQLite integration fixtures do not use PostgreSQL roles.
        if (db.Database.ProviderName == "Microsoft.EntityFrameworkCore.Sqlite") return true;
        if (!db.Database.IsNpgsql()) return false;
        try
        {
            await db.Database.OpenConnectionAsync(ct);
            return await RestrictedAsync((NpgsqlConnection)db.Database.GetDbConnection(), ct);
        }
        catch (NpgsqlException) { return false; }
    }

    internal static async Task<bool> RestrictedAsync(NpgsqlConnection db, CancellationToken ct)
    {
        if (db.State != System.Data.ConnectionState.Open ||
            !db.Database.StartsWith("ahaarly_learning_", StringComparison.Ordinal))
            return false;
        await using var command = new NpgsqlCommand("""
            SELECT current_user = session_user
                AND EXISTS (SELECT 1 FROM pg_roles r WHERE r.rolname=current_user AND r.rolcanlogin)
                AND NOT EXISTS (SELECT 1 FROM pg_roles r WHERE
                    (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls)
                    AND pg_has_role(current_user,r.oid,'MEMBER'))
                AND NOT EXISTS (SELECT 1 FROM pg_database d WHERE d.datname=current_database()
                    AND pg_has_role(current_user,d.datdba,'MEMBER'))
                AND NOT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname NOT IN ('public','learning','information_schema')
                    AND nspname NOT LIKE 'pg_%')
                AND NOT EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f','S'))
                AND has_schema_privilege(current_user,'learning','USAGE')
                AND NOT has_schema_privilege(current_user,'learning','CREATE')
                AND NOT has_schema_privilege(current_user,'public','CREATE')
                AND NOT has_database_privilege(current_user,current_database(),'CREATE')
                AND NOT has_database_privilege(current_user,current_database(),'TEMP')
                AND has_table_privilege(current_user,'learning.review_decisions','INSERT')
                AND has_table_privilege(current_user,'learning.revision_links','INSERT')
                AND has_table_privilege(current_user,'learning.candidates','INSERT')
                AND has_table_privilege(current_user,'learning.audit_entries','INSERT')
                AND has_column_privilege(current_user,'learning.worker_control','Version','UPDATE')
                AND has_column_privilege(current_user,'learning.job_checkpoints','State','UPDATE')
                AND NOT has_table_privilege(current_user,'learning.schema_versions','SELECT')
                AND NOT EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname='learning' AND c.relkind IN ('r','p') AND
                    (has_table_privilege(current_user,c.oid,'DELETE,TRUNCATE,UPDATE,TRIGGER')
                     OR (c.relname NOT IN ('review_decisions','revision_links','candidates','audit_entries','recall_invalidations')
                         AND has_table_privilege(current_user,c.oid,'INSERT'))
                     OR (c.relname NOT IN ('worker_control','job_checkpoints')
                         AND has_any_column_privilege(current_user,c.oid,'UPDATE'))))
                AND NOT has_column_privilege(current_user,'learning.job_checkpoints','Attempts','UPDATE')
                AND NOT has_column_privilege(current_user,'learning.job_checkpoints','ReservedTokens','UPDATE')
            """, db);
        try { return await command.ExecuteScalarAsync(ct) is true; }
        catch (PostgresException) { return false; }
    }
}
