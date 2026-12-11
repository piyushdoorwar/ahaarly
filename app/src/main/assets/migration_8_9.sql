ALTER TABLE usage_log ADD COLUMN uid TEXT NOT NULL DEFAULT '';
UPDATE usage_log SET uid = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || substr(hex(randomblob(2)),2) || '-' || substr('89ab', (random() & 3) + 1, 1) || substr(hex(randomblob(2)),2) || '-' || hex(randomblob(6))) WHERE uid = '';
CREATE UNIQUE INDEX IF NOT EXISTS index_usage_log_uid ON usage_log(uid);
CREATE TABLE IF NOT EXISTS sync_outbox (table_name TEXT NOT NULL, row_id TEXT NOT NULL, operation TEXT NOT NULL, changed_at INTEGER NOT NULL, PRIMARY KEY(table_name, row_id));
CREATE TABLE IF NOT EXISTS sync_clock (id INTEGER NOT NULL, last_change INTEGER NOT NULL, PRIMARY KEY(id));
CREATE TABLE IF NOT EXISTS sync_setting (id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY(id));
