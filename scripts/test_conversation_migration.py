"""Exercise the same SQLite migration asset that Room uses in the app."""
import json
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCHEMAS = ROOT / "app/schemas/com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase"


def schema(version):
    return json.loads((SCHEMAS / f"{version}.json").read_text())["database"]["entities"]


def create(db, version):
    for entity in schema(version):
        table = entity["tableName"]
        db.execute(entity["createSql"].replace("${TABLE_NAME}", table))
        for index in entity.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", table))


class ConversationMigrationTest(unittest.TestCase):
    def test_ul_07_schema_11_adds_device_local_credits_micro(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 10)
            database.executescript((ROOT / "app/src/main/assets/sync_triggers.sql").read_text())
            create(expected, 11)
            usage = (1, 100, "chat", "2026-12-16", "claude-haiku-5-5", 10, 20, 30, 40,
                     "end_turn", "req_ant_01", "text", "v1", "uid-1")
            database.execute("INSERT INTO usage_log VALUES (" + ",".join("?" for _ in usage) + ")", usage)
            database.execute("DELETE FROM sync_outbox")
            database.executescript((ROOT / "app/src/main/assets/migration_10_11.sql").read_text())
            self.assertEqual(database.execute("SELECT * FROM usage_log").fetchone(), usage + (None,))
            self.assertEqual(database.execute("PRAGMA table_info('usage_log')").fetchall(),
                             expected.execute("PRAGMA table_info('usage_log')").fetchall())
            database.execute("UPDATE usage_log SET credits_micro = 110000 WHERE request_id = 'req_ant_01'")
            self.assertEqual(database.execute("SELECT credits_micro FROM usage_log WHERE id = 1").fetchone(), (110000,))
            self.assertEqual(database.execute("SELECT COUNT(*) FROM sync_outbox").fetchone()[0], 0)

    def test_ds_01_to_04_outbox_upgrade_clock_and_health_connect_exclusion(self):
        with sqlite3.connect(":memory:") as db:
            create(db, 8)
            db.execute("INSERT INTO usage_log (created_at,purpose,model,input_tokens,output_tokens,cache_creation_tokens,cache_read_tokens) VALUES (100,'chat','fixture',1,2,0,0)")
            db.executescript((ROOT / "app/src/main/assets/migration_8_9.sql").read_text())
            db.executescript((ROOT / "app/src/main/assets/sync_triggers.sql").read_text())
            uid = db.execute("SELECT uid FROM usage_log").fetchone()[0]
            import uuid
            self.assertEqual(str(uuid.UUID(uid)), uid)
            self.assertEqual(uuid.UUID(uid).version, 4)
            self.assertEqual(db.execute("SELECT COUNT(*) FROM sync_outbox").fetchone()[0], 0)
            db.execute("UPDATE sync_clock SET last_change=9999999999999 WHERE id=1")
            food = ("food", "2026-01-01", 150, 0, "lunch", "Fixture", None, 1.0, "cup", 100.0,
                    5.0, 15.0, 2.0, None, "{}", "high", None, "claude", None, None, "confirmed",
                    None, 1, None, None, 100, 100, None, None)
            db.execute("INSERT INTO food_entry VALUES (" + ",".join("?" for _ in food) + ")", food)
            before = db.execute("SELECT operation,changed_at FROM sync_outbox WHERE row_id='food'").fetchone()
            self.assertEqual(before, ("upsert", 10000000000000))
            db.execute("UPDATE food_entry SET status='synced', hc_record_id='local', synced_at=500, updated_at=500 WHERE id='food'")
            self.assertEqual(db.execute("SELECT operation,changed_at FROM sync_outbox WHERE row_id='food'").fetchone(), before)
            db.execute("UPDATE food_entry SET quantity=2, updated_at=600 WHERE id='food'")
            after = db.execute("SELECT operation,changed_at FROM sync_outbox WHERE row_id='food'").fetchone()
            self.assertEqual(after, ("upsert", before[1] + 1))
            db.execute("DELETE FROM sync_outbox WHERE row_id='food' AND changed_at=?", (before[1],))
            self.assertEqual(db.execute("SELECT COUNT(*) FROM sync_outbox WHERE row_id='food'").fetchone()[0], 1)
            db.execute("DELETE FROM food_entry WHERE id='food'")
            self.assertEqual(db.execute("SELECT operation,changed_at FROM sync_outbox WHERE row_id='food'").fetchone(), ("delete", after[1] + 1))
            db.execute("DELETE FROM usage_log WHERE uid=?", (uid,))
            self.assertEqual(db.execute("SELECT row_id,operation FROM sync_outbox WHERE table_name='usage_log'").fetchone(), (uid, "delete"))
            db.execute("INSERT INTO sync_setting VALUES ('profile','{}')")
            self.assertEqual(db.execute("SELECT operation FROM sync_outbox WHERE table_name='settings' AND row_id='profile'").fetchone(), ("upsert",))
            before = db.execute("SELECT last_change FROM sync_clock").fetchone()[0]
            db.execute("UPDATE sync_setting SET data='{}' WHERE id='profile'")
            self.assertEqual(db.execute("SELECT last_change FROM sync_clock").fetchone()[0], before)

    def test_ds_01_every_table_insert_update_delete_and_rollback(self):
        with sqlite3.connect(":memory:") as db:
            create(db, 8)
            db.executescript((ROOT / "app/src/main/assets/migration_8_9.sql").read_text())
            db.executescript((ROOT / "app/src/main/assets/sync_triggers.sql").read_text())
            cases = [
                ("conversation", "id", "title", ("chat", None, 100, 100, "Before", 0), "After"),
                ("message", "id", "text", ("message", "2026-01-01", "user", "Before", None, "[]", 0, 100, "chat", None, None, None, None), "After"),
                ("chat_action", "id", "state", ("action", "message", "fixture", "{}", "ready"), "confirmed"),
                ("my_food", "id", "data", ("saved", "{}", 100), '{"name":"Fixture"}'),
                ("drink_entry", "id", "volumeMl", ("drink", "2026-01-01", 100, 0, "Water", 1, 200.0, None, None, "local", 1, 0, None), 300.0),
                ("usage_log", "uid", "output_tokens", (1, 100, "chat", None, "fixture", 1, 2, 0, 0, None, None, None, None, "uid-fixture"), 3),
                ("sync_setting", "id", "data", ("preferences", "{}"), '{"photoDays":7}'),
            ]
            for table, key, field, row, value in cases:
                logical = "settings" if table == "sync_setting" else table
                record_id = row[-1] if key == "uid" else row[0]
                db.execute(f"INSERT INTO {table} VALUES ({','.join('?' for _ in row)})", row)
                inserted = db.execute("SELECT operation,changed_at FROM sync_outbox WHERE table_name=? AND row_id=?", (logical, record_id)).fetchone()
                self.assertEqual(inserted[0], "upsert", table)
                db.execute(f"UPDATE {table} SET {field}=? WHERE {key}=?", (value, record_id))
                changed = db.execute("SELECT operation,changed_at FROM sync_outbox WHERE table_name=? AND row_id=?", (logical, record_id)).fetchone()
                self.assertGreater(changed[1], inserted[1], table)
                db.execute("SAVEPOINT undo")
                db.execute(f"DELETE FROM {table} WHERE {key}=?", (record_id,))
                self.assertEqual(db.execute("SELECT operation FROM sync_outbox WHERE table_name=? AND row_id=?", (logical, record_id)).fetchone()[0], "delete")
                db.execute("ROLLBACK TO undo")
                db.execute("RELEASE undo")
                self.assertEqual(db.execute("SELECT operation,changed_at FROM sync_outbox WHERE table_name=? AND row_id=?", (logical, record_id)).fetchone(), changed)
                db.execute(f"DELETE FROM {table} WHERE {key}=?", (record_id,))
                self.assertEqual(db.execute("SELECT operation FROM sync_outbox WHERE table_name=? AND row_id=?", (logical, record_id)).fetchone()[0], "delete")

    def test_ds_04_drink_sync_metadata_does_not_enqueue(self):
        with sqlite3.connect(":memory:") as db:
            create(db, 8)
            db.executescript((ROOT / "app/src/main/assets/migration_8_9.sql").read_text())
            db.executescript((ROOT / "app/src/main/assets/sync_triggers.sql").read_text())
            db.execute("INSERT INTO drink_entry VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                       ("drink", "2026-01-01", 100, 0, "Water", 1, 200.0, None, None, "pending", 1, 0, None))
            db.execute("DELETE FROM sync_outbox")
            db.execute("UPDATE drink_entry SET status='synced', mayBeSynced=1, syncVersion=2, syncError='fixture' WHERE id='drink'")
            self.assertEqual(db.execute("SELECT COUNT(*) FROM sync_outbox").fetchone()[0], 0)
            db.execute("UPDATE drink_entry SET status='pending_delete' WHERE id='drink'")
            self.assertEqual(db.execute("SELECT operation FROM sync_outbox WHERE row_id='drink'").fetchone()[0], "upsert")

    def test_cl_18_schema_8_retains_existing_data_without_inventing_provenance(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 7)
            create(expected, 8)
            message = ("old-reply", "2026-01-01", "assistant", "Invented bowl", None,
                       "[]", 0, 100, "day:2026-01-01", None, None)
            usage = (1, 100, "chat", "2026-01-01", "fixture-model", 10, 20, 30, 40,
                     "end_turn", None, "text")
            database.execute("INSERT INTO message VALUES (" + ",".join("?" for _ in message) + ")", message)
            database.execute("INSERT INTO usage_log VALUES (" + ",".join("?" for _ in usage) + ")", usage)
            database.executescript((ROOT / "app/src/main/assets/migration_7_8.sql").read_text())
            self.assertEqual(database.execute("SELECT * FROM message").fetchone(), message + (None, None))
            self.assertEqual(database.execute("SELECT * FROM usage_log").fetchone(), usage + (None,))
            for table in ("message", "usage_log"):
                self.assertEqual(database.execute(f"PRAGMA table_info('{table}')").fetchall(),
                                 expected.execute(f"PRAGMA table_info('{table}')").fetchall())

    def test_sk_50_schema_7_retains_log_and_tool_history(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 6)
            create(expected, 7)
            message = ("proposal", "2026-01-01", "assistant", None, None, '[{"type":"tool_use"}]',
                       0, 100, "day:2026-01-01", None)
            database.execute("INSERT INTO message VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", message)
            food = ("food", "2026-01-01", 150, 0, "lunch", "Invented bowl", None, 1.0, "cup", 100.0,
                    5.0, 15.0, 2.0, None, "{}", "high", None, "claude", "proposal", None, "synced",
                    "hc-fixture", 3, 160, None, 100, 200, None)
            database.execute(f"INSERT INTO food_entry VALUES ({','.join('?' for _ in food)})", food)
            database.executescript((ROOT / "app/src/main/assets/migration_6_7.sql").read_text())
            self.assertEqual(database.execute("SELECT * FROM message").fetchone(), message + (None,))
            self.assertEqual(database.execute("SELECT * FROM food_entry").fetchone(), food + (None,))
            for table in ("message", "food_entry"):
                self.assertEqual(database.execute(f"PRAGMA table_info('{table}')").fetchall(),
                                 expected.execute(f"PRAGMA table_info('{table}')").fetchall())

    def test_fr_05_an_unanswered_turn_survives_the_schema_6_migration(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 5)
            create(expected, 6)
            message = ("invented-turn", "2026-01-01", "user", "Invented oats",
                       '["2026-01-01/label.jpg"]', "[]", 1, 123, "day:2026-01-01")
            database.execute("INSERT INTO message VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", message)
            database.executescript((ROOT / "app/src/main/assets/migration_5_6.sql").read_text())
            self.assertEqual(database.execute("SELECT * FROM message").fetchone(), message + (None,))
            database.execute("UPDATE message SET reply_failure = 'auth' WHERE id = ?", (message[0],))
            self.assertEqual(database.execute("SELECT * FROM message").fetchone(), message + ("auth",))
            self.assertEqual(database.execute("PRAGMA table_info('message')").fetchall(),
                             expected.execute("PRAGMA table_info('message')").fetchall())

    def test_DS_15_restore_watermark_preserves_later_changes(self):
        with sqlite3.connect(":memory:") as database:
            create(database, 9)
            database.executescript((ROOT / "app/src/main/assets/sync_triggers.sql").read_text())
            database.execute("INSERT INTO conversation VALUES ('restored',NULL,100,100,'Fixture',0)")
            watermark = database.execute("SELECT last_change FROM sync_clock WHERE id=1").fetchone()[0]
            database.execute("UPDATE conversation SET title='New edit' WHERE id='restored'")
            database.execute("INSERT INTO conversation VALUES ('later',NULL,100,100,'Fixture',0)")
            database.execute("DELETE FROM sync_outbox WHERE changed_at <= ?", (watermark,))
            pending = database.execute("SELECT row_id FROM sync_outbox ORDER BY row_id").fetchall()
            self.assertEqual(pending, [("later",), ("restored",)])

    def test_schema_3_preserves_data_and_starts_without_a_pending_restore(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 2)
            create(expected, 3)
            conversation = ("invented-chat", None, 100, 200, "Lunch ideas", 0)
            database.execute("INSERT INTO conversation VALUES (?, ?, ?, ?, ?, ?)", conversation)
            database.executescript((ROOT / "app/src/main/assets/migration_2_3.sql").read_text())

            self.assertEqual(database.execute("SELECT * FROM conversation").fetchone(), conversation)
            self.assertEqual(database.execute("SELECT * FROM backup_restore").fetchall(), [])
            self.assertEqual(database.execute("PRAGMA table_info('backup_restore')").fetchall(),
                             expected.execute("PRAGMA table_info('backup_restore')").fetchall())

    def test_schema_4_preserves_existing_data_and_adds_the_drink_log(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 3)
            create(expected, 4)
            conversation = ("invented-chat", None, 100, 200, "Lunch ideas", 0)
            database.execute("INSERT INTO conversation VALUES (?, ?, ?, ?, ?, ?)", conversation)
            database.executescript((ROOT / "app/src/main/assets/migration_3_4.sql").read_text())

            self.assertEqual(database.execute("SELECT * FROM conversation").fetchone(), conversation)
            self.assertEqual(database.execute("SELECT * FROM drink_entry").fetchall(), [])
            for pragma in ("table_info('drink_entry')", "index_list('drink_entry')",
                           "index_info('index_drink_entry_foodEntryId')",
                           "index_info('index_drink_entry_proposalMessageId')",
                           "index_info('index_drink_entry_date')"):
                self.assertEqual(database.execute(f"PRAGMA {pragma}").fetchall(),
                                 expected.execute(f"PRAGMA {pragma}").fetchall())

    def test_preserves_legacy_threads_proposals_photos_and_sync_ids(self):
        with sqlite3.connect(":memory:") as database, sqlite3.connect(":memory:") as expected:
            create(database, 1)
            create(expected, 2)
            database.executemany(
                "INSERT INTO message VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                [
                    ("message-1", "2026-01-01", "user", "Invented bowl", '["2026-01-01/photo.jpg"]', "[]", 0, 100),
                    ("message-2", "2026-01-01", "assistant", None, None, "[]", 0, 200),
                    ("message-3", "2026-01-02", "user", None, None, "[]", 1, 300),
                ],
            )
            food = (
                "food-1", "2026-01-01", 150, 19800, "lunch", "Fictional bowl", None, 1.0, "cup",
                100.0, 5.0, 15.0, 2.0, 0.0, '{"calcium":17}', "high", None, "claude", "message-2",
                None, "synced", "hc-fixture", 3, 160, None, 100, 200,
            )
            parameters = ",".join("?" for _ in food)
            database.execute(f"INSERT INTO food_entry VALUES ({parameters})", food)
            before = database.execute("SELECT * FROM message ORDER BY rowid").fetchall()
            database.executescript((ROOT / "app/src/main/assets/migration_1_2.sql").read_text())
            self.assertEqual(database.execute("SELECT * FROM food_entry").fetchone(), food + (None,))
            self.assertEqual(
                database.execute("SELECT * FROM message ORDER BY rowid").fetchall(),
                [row + ("day:" + row[1],) for row in before],
            )
            self.assertEqual(database.execute(
                "SELECT id, created_at, last_used_at, title FROM conversation ORDER BY id"
            ).fetchall(), [
                ("day:2026-01-01", 100, 200, "Invented bowl"),
                ("day:2026-01-02", 300, 300, "Food log"),
            ])
            for entity in schema(2):
                table = entity["tableName"]
                self.assertEqual(database.execute(f"PRAGMA table_info('{table}')").fetchall(),
                                 expected.execute(f"PRAGMA table_info('{table}')").fetchall())
                indices = "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = ? ORDER BY name"
                self.assertEqual(database.execute(indices, (table,)).fetchall(),
                                 expected.execute(indices, (table,)).fetchall())


if __name__ == "__main__":
    unittest.main()
