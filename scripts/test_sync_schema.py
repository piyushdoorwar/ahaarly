"""DS-01..04: compare a real Room-generated schema with the upgrade asset."""
import sqlite3
from test_conversation_migration import ROOT, SCHEMAS, create, schema

ASSETS = ROOT / "app/src/main/assets"

with sqlite3.connect(":memory:") as migrated, sqlite3.connect(":memory:") as fresh:
    create(migrated, 8)
    migrated.executescript((ASSETS / "migration_8_9.sql").read_text())
    migrated.executescript((ASSETS / "sync_triggers.sql").read_text())
    create(fresh, 9)
    fresh.executescript((ASSETS / "sync_triggers.sql").read_text())
    for entity in schema(9):
        table = entity["tableName"]
        assert migrated.execute(f"PRAGMA table_info('{table}')").fetchall() == fresh.execute(f"PRAGMA table_info('{table}')").fetchall(), table
        # SQLite normalizes identifier quotes differently in ALTER/CREATE; compare index structure.
        def indices(db):
            return [(row[1], row[2], db.execute(f"PRAGMA index_info('{row[1]}')").fetchall())
                    for row in sorted(db.execute(f"PRAGMA index_list('{table}')").fetchall(), key=lambda row: row[1])]
        assert indices(migrated) == indices(fresh), table
    assert migrated.execute("SELECT COUNT(*) FROM sqlite_master WHERE type='trigger' AND name LIKE 'sync_%'").fetchone()[0] == 24
    fresh.execute("INSERT INTO conversation VALUES ('new',NULL,100,100,'Fixture',0)")
    assert fresh.execute("SELECT table_name,row_id,operation FROM sync_outbox").fetchone() == ("conversation", "new", "upsert")
    assert fresh.execute("SELECT last_change FROM sync_clock WHERE id=1").fetchone()[0] > 0

# SC-12b: compare the new local-only receipt table to the Room-generated v10 schema.
with sqlite3.connect(":memory:") as migrated, sqlite3.connect(":memory:") as fresh:
    create(migrated, 9)
    migrated.executescript((ASSETS / "migration_9_10.sql").read_text())
    create(fresh, 10)
    table = "my_food_catalog_receipt"
    assert migrated.execute(f"PRAGMA table_info('{table}')").fetchall() == fresh.execute(f"PRAGMA table_info('{table}')").fetchall()
    assert migrated.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0] == 0

print("DS-01..04 and SC-12b: migrations match generated schema")
