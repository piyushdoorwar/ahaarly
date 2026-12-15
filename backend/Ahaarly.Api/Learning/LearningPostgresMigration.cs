using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using Npgsql;

namespace Ahaarly.Api.Learning;

// Explicit maintenance entry point only; never called by Program, ordinary catalog
// migration, request handling, or a worker. Frozen SQL is independent of the live EF model.
internal static partial class LearningPostgresMigration
{
    internal const int LatestVersion = 2;
    private const long MigrationLock = 0x41484141524C5903;
    private static readonly string[] Resources = ["001_initial.sql", "002_engineering_reproductions.sql"];

    private static string Script(int version)
    {
        using var stream = typeof(LearningPostgresMigration).Assembly.GetManifestResourceStream(
            "learning-migration-" + Resources[version - 1]) ?? throw new InvalidOperationException("Missing learning migration.");
        using var reader = new StreamReader(stream);
        return reader.ReadToEnd();
    }

    private static string Digest(string script) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(script)));

    private static async Task Exec(NpgsqlConnection connection, NpgsqlTransaction tx, string sql, CancellationToken ct)
    {
        await using var cmd = new NpgsqlCommand(sql, connection, tx);
        await cmd.ExecuteNonQueryAsync(ct);
    }

    private static async Task<object?> Scalar(NpgsqlConnection connection, NpgsqlTransaction tx, string sql, CancellationToken ct)
    {
        await using var cmd = new NpgsqlCommand(sql, connection, tx);
        return await cmd.ExecuteScalarAsync(ct);
    }

    private static void Dedicated(NpgsqlConnection connection)
    {
        if (!connection.Database.StartsWith("ahaarly_learning_", StringComparison.Ordinal) ||
            connection.State != System.Data.ConnectionState.Open)
            throw new InvalidOperationException("Open a dedicated learning database explicitly.");
    }

    private static async Task Fence(NpgsqlConnection connection, NpgsqlTransaction tx, CancellationToken ct)
    {
        // The transaction-scoped advisory lock serializes version checks, DDL and grants.
        await Exec(connection, tx, $"SELECT pg_advisory_xact_lock({MigrationLock})", ct);
        if ((bool)(await Scalar(connection, tx, """
            SELECT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname NOT IN ('public','learning','information_schema')
                AND nspname NOT LIKE 'pg_%')
              OR EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f','S'))
            """, ct))!)
            throw new InvalidOperationException("Learning migration cannot run beside application data.");
    }

    private static async Task<int> Version(NpgsqlConnection connection, NpgsqlTransaction tx, CancellationToken ct)
    {
        if ((bool)(await Scalar(connection, tx, "SELECT to_regnamespace('learning') IS NOT NULL", ct))!)
        {
            if (!(bool)(await Scalar(connection, tx, "SELECT to_regclass('learning.schema_versions') IS NOT NULL", ct))!)
                throw new InvalidOperationException("Unversioned learning schema; explicit operator reconciliation required.");
        }
        else
        {
            await Exec(connection, tx, """
                CREATE SCHEMA learning;
                REVOKE ALL ON SCHEMA learning FROM PUBLIC;
                CREATE TABLE learning.schema_versions (
                    "Version" integer PRIMARY KEY, "Checksum" varchar(64) NOT NULL,
                    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL,
                    "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL);
                """, ct);
        }
        await using var cmd = new NpgsqlCommand("""
            SELECT "Version","Checksum" FROM learning.schema_versions ORDER BY "Version"
            """, connection, tx);
        await using var reader = await cmd.ExecuteReaderAsync(ct);
        var current = 0;
        while (await reader.ReadAsync(ct))
        {
            current++;
            if (current > LatestVersion || reader.GetInt32(0) != current ||
                reader.GetString(1) != Digest(Script(current)))
                throw new InvalidOperationException("Unknown, missing or modified learning migration history.");
        }
        return current;
    }

    internal static async Task MigrateAsync(NpgsqlConnection connection, int target = LatestVersion,
        CancellationToken ct = default)
    {
        Dedicated(connection);
        if (target is < 1 or > LatestVersion) throw new ArgumentOutOfRangeException(nameof(target));
        // One atomic transaction for the requested upgrade, including history. A failed
        // or interrupted upgrade cannot publish either partial DDL or a version receipt.
        await using var tx = await connection.BeginTransactionAsync(ct);
        await Fence(connection, tx, ct);
        var current = await Version(connection, tx, ct);
        if (current > target) throw new InvalidOperationException("Learning schema downgrade refused.");
        for (var version = current + 1; version <= target; version++)
        {
            var script = Script(version);
            await Exec(connection, tx, script, ct);
            await using var insert = new NpgsqlCommand("""
                INSERT INTO learning.schema_versions
                  ("Version","Checksum","CreatedAt","UpdatedAt","CreatedBy","UpdatedBy")
                VALUES (@version,@checksum,now(),now(),'system','system')
                """, connection, tx);
            insert.Parameters.AddWithValue("version", version);
            insert.Parameters.AddWithValue("checksum", Digest(script));
            await insert.ExecuteNonQueryAsync(ct);
        }
        await tx.CommitAsync(ct);
    }

    [GeneratedRegex("^[a-z][a-z0-9_]{0,62}$", RegexOptions.CultureInvariant)]
    private static partial Regex RoleName();

    // Roles are pre-provisioned NOLOGIN, unprivileged groups. Separate login
    // provisioning, instance/network isolation and secret distribution are operator tasks.
    internal static async Task GrantAsync(NpgsqlConnection connection, string worker, string reviewer, string readOnly,
        CancellationToken ct = default)
    {
        Dedicated(connection);
        var roles = new[] { worker, reviewer, readOnly };
        if (roles.Distinct(StringComparer.Ordinal).Count() != roles.Length ||
            roles.Any(role => !RoleName().IsMatch(role) || role.StartsWith("pg_", StringComparison.Ordinal)))
            throw new ArgumentException("Distinct unprivileged learning group roles required.");
        await using var tx = await connection.BeginTransactionAsync(ct);
        await Fence(connection, tx, ct);
        if (await Version(connection, tx, ct) != LatestVersion)
            throw new InvalidOperationException("Learning schema must be current before grants.");
        foreach (var role in roles)
        {
            await using var check = new NpgsqlCommand("""
                SELECT EXISTS (SELECT 1 FROM pg_roles r WHERE r.rolname=@role AND NOT
                    (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls OR r.rolcanlogin)
                    AND r.rolname <> current_user
                    AND NOT EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid)
                    AND NOT EXISTS (SELECT 1 FROM pg_namespace n WHERE n.nspowner=r.oid)
                    AND NOT EXISTS (SELECT 1 FROM pg_class c WHERE c.relowner=r.oid)
                    AND NOT EXISTS (SELECT 1 FROM pg_database d WHERE d.datdba=r.oid))
                """, connection, tx);
            check.Parameters.AddWithValue("role", role);
            if (!(bool)(await check.ExecuteScalarAsync(ct))!)
                throw new InvalidOperationException("Learning role is missing or has broader privileges.");
        }
        // Identifier validation above prevents SQL interpolation of arbitrary text.
        static string Q(string role) => "\"" + role + "\"";
        var all = string.Join(", ", roles.Select(Q));
        var w = Q(worker);
        var r = Q(reviewer);
        var dataTables = "learning.candidates, learning.evaluations, learning.audit_entries, learning.job_checkpoints, " +
            "learning.worker_control, learning.review_decisions, learning.revision_links, learning.monitoring, " +
            "learning.evidence_windows, learning.recall_enrollments, learning.recall_invalidations, learning.engineering_reproductions";
        await Exec(connection, tx, $"""
            REVOKE ALL ON SCHEMA learning FROM PUBLIC, {all};
            REVOKE ALL ON SCHEMA public FROM PUBLIC, {all};
            REVOKE ALL ON ALL TABLES IN SCHEMA learning FROM PUBLIC, {all};
            REVOKE ALL ("Restriction","Version","UpdatedAt") ON learning.worker_control FROM PUBLIC, {all};
            REVOKE ALL ("State","Version","Attempts","ReservedTokens","ReservedCost","ReservedTimeMs","Fence",
                "LeaseUntil","NextAttemptAt","UpdatedAt") ON learning.job_checkpoints FROM PUBLIC, {all};
            REVOKE ALL ON ALL SEQUENCES IN SCHEMA learning FROM PUBLIC, {all};
            REVOKE ALL ON DATABASE "{connection.Database.Replace("\"", "\"\"")}" FROM PUBLIC, {all};
            GRANT CONNECT ON DATABASE "{connection.Database.Replace("\"", "\"\"")}" TO {all};
            GRANT USAGE ON SCHEMA learning TO {all};
            GRANT SELECT ON {dataTables} TO {all};
            GRANT INSERT ON learning.candidates, learning.evaluations, learning.audit_entries,
                learning.job_checkpoints, learning.monitoring, learning.evidence_windows,
                learning.recall_enrollments, learning.recall_invalidations, learning.engineering_reproductions TO {w};
            GRANT INSERT ON learning.review_decisions, learning.revision_links, learning.candidates,
                learning.audit_entries, learning.recall_invalidations TO {r};
            GRANT UPDATE ("Restriction","Version","UpdatedAt") ON learning.worker_control TO {w}, {r};
            GRANT UPDATE ("State","Version","Attempts","ReservedTokens","ReservedCost","ReservedTimeMs","Fence",
                "LeaseUntil","NextAttemptAt","UpdatedAt") ON learning.job_checkpoints TO {w};
            GRANT UPDATE ("State","Version","Fence","LeaseUntil","NextAttemptAt","UpdatedAt")
                ON learning.job_checkpoints TO {r};
            """, ct);
        await tx.CommitAsync(ct);
    }
}
