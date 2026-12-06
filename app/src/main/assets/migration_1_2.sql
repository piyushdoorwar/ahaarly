CREATE TABLE conversation (id TEXT NOT NULL PRIMARY KEY, daily_date TEXT, created_at INTEGER NOT NULL,
        last_used_at INTEGER NOT NULL, title TEXT NOT NULL, renamed INTEGER NOT NULL);

INSERT INTO conversation (id, daily_date, created_at, last_used_at, title, renamed)
        SELECT 'day:' || date, date, MIN(created_at), MAX(created_at),
        COALESCE((SELECT substr(trim(m.text), 1, 56) FROM message m WHERE m.date = d.date AND m.role = 'user'
                  AND length(trim(m.text)) > 0 ORDER BY m.rowid LIMIT 1), 'Food log'), 0
        FROM message d GROUP BY date;

ALTER TABLE message ADD COLUMN chat_id TEXT NOT NULL DEFAULT '';

UPDATE message SET chat_id = 'day:' || date;

CREATE INDEX index_message_chat_id ON message(chat_id);

CREATE TABLE my_food (id TEXT NOT NULL PRIMARY KEY, data TEXT NOT NULL, updated_at INTEGER NOT NULL);

CREATE TABLE chat_action (id TEXT NOT NULL PRIMARY KEY, message_id TEXT NOT NULL, type TEXT NOT NULL,
        payload TEXT NOT NULL, state TEXT NOT NULL);

CREATE INDEX index_chat_action_message_id ON chat_action(message_id);

CREATE TABLE food_entry_new (id TEXT NOT NULL PRIMARY KEY, date TEXT NOT NULL, eaten_at INTEGER NOT NULL,
        eaten_at_offset INTEGER NOT NULL, meal_type TEXT NOT NULL, name TEXT NOT NULL, brand TEXT, quantity REAL NOT NULL,
        unit TEXT NOT NULL, kcal REAL NOT NULL, protein_g REAL NOT NULL, carbs_g REAL NOT NULL, fat_g REAL NOT NULL,
        fiber_g REAL, nutrients TEXT NOT NULL, confidence TEXT NOT NULL, note TEXT, source TEXT NOT NULL,
        proposal_message_id TEXT, my_food_id TEXT, status TEXT NOT NULL, hc_record_id TEXT, hc_version INTEGER NOT NULL,
        synced_at INTEGER, sync_error TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, product_size TEXT);

INSERT INTO food_entry_new SELECT food_entry.*, NULL FROM food_entry ORDER BY rowid;

DROP TABLE food_entry;

ALTER TABLE food_entry_new RENAME TO food_entry;

CREATE INDEX index_food_entry_date ON food_entry(date);

CREATE INDEX index_food_entry_proposal_message_id ON food_entry(proposal_message_id);
