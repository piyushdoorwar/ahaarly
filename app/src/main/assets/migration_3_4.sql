CREATE TABLE IF NOT EXISTS drink_entry (
    id TEXT NOT NULL PRIMARY KEY,
    date TEXT NOT NULL,
    consumedAt INTEGER NOT NULL,
    offsetSeconds INTEGER NOT NULL,
    label TEXT NOT NULL,
    plainWater INTEGER NOT NULL,
    volumeMl REAL NOT NULL,
    foodEntryId TEXT,
    proposalMessageId TEXT,
    status TEXT NOT NULL,
    syncVersion INTEGER NOT NULL,
    mayBeSynced INTEGER NOT NULL,
    syncError TEXT
);
CREATE INDEX IF NOT EXISTS index_drink_entry_date ON drink_entry(date);
CREATE UNIQUE INDEX IF NOT EXISTS index_drink_entry_foodEntryId ON drink_entry(foodEntryId);
CREATE INDEX IF NOT EXISTS index_drink_entry_proposalMessageId ON drink_entry(proposalMessageId);
