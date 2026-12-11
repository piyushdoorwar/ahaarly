INSERT OR IGNORE INTO sync_clock (id, last_change) VALUES (1, 0);
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_food_entry_insert
AFTER INSERT ON food_entry
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('food_entry', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_food_entry_update
AFTER UPDATE ON food_entry
WHEN OLD.date IS NOT NEW.date
  OR OLD.eaten_at IS NOT NEW.eaten_at
  OR OLD.eaten_at_offset IS NOT NEW.eaten_at_offset
  OR OLD.meal_type IS NOT NEW.meal_type
  OR OLD.name IS NOT NEW.name
  OR OLD.brand IS NOT NEW.brand
  OR OLD.quantity IS NOT NEW.quantity
  OR OLD.unit IS NOT NEW.unit
  OR OLD.kcal IS NOT NEW.kcal
  OR OLD.protein_g IS NOT NEW.protein_g
  OR OLD.carbs_g IS NOT NEW.carbs_g
  OR OLD.fat_g IS NOT NEW.fat_g
  OR OLD.fiber_g IS NOT NEW.fiber_g
  OR OLD.nutrients IS NOT NEW.nutrients
  OR OLD.confidence IS NOT NEW.confidence
  OR OLD.note IS NOT NEW.note
  OR OLD.source IS NOT NEW.source
  OR OLD.proposal_message_id IS NOT NEW.proposal_message_id
  OR OLD.my_food_id IS NOT NEW.my_food_id
  OR OLD.created_at IS NOT NEW.created_at
  OR OLD.product_size IS NOT NEW.product_size
  OR OLD.edit_snapshot IS NOT NEW.edit_snapshot
  OR CASE WHEN OLD.status IN ('confirmed','synced','sync_failed') THEN 'confirmed' ELSE OLD.status END IS NOT CASE WHEN NEW.status IN ('confirmed','synced','sync_failed') THEN 'confirmed' ELSE NEW.status END
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('food_entry', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_food_entry_delete
AFTER DELETE ON food_entry
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('food_entry', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_drink_entry_insert
AFTER INSERT ON drink_entry
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('drink_entry', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_drink_entry_update
AFTER UPDATE ON drink_entry
WHEN OLD.date IS NOT NEW.date
  OR OLD.consumedAt IS NOT NEW.consumedAt
  OR OLD.offsetSeconds IS NOT NEW.offsetSeconds
  OR OLD.label IS NOT NEW.label
  OR OLD.plainWater IS NOT NEW.plainWater
  OR OLD.volumeMl IS NOT NEW.volumeMl
  OR OLD.foodEntryId IS NOT NEW.foodEntryId
  OR OLD.proposalMessageId IS NOT NEW.proposalMessageId
  OR CASE WHEN OLD.status IN ('local','pending','synced') THEN 'local' ELSE OLD.status END IS NOT CASE WHEN NEW.status IN ('local','pending','synced') THEN 'local' ELSE NEW.status END
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('drink_entry', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_drink_entry_delete
AFTER DELETE ON drink_entry
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('drink_entry', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_conversation_insert
AFTER INSERT ON conversation
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('conversation', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_conversation_update
AFTER UPDATE ON conversation
WHEN OLD.daily_date IS NOT NEW.daily_date
  OR OLD.created_at IS NOT NEW.created_at
  OR OLD.last_used_at IS NOT NEW.last_used_at
  OR OLD.title IS NOT NEW.title
  OR OLD.renamed IS NOT NEW.renamed
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('conversation', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_conversation_delete
AFTER DELETE ON conversation
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('conversation', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_message_insert
AFTER INSERT ON message
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('message', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_message_update
AFTER UPDATE ON message
WHEN OLD.date IS NOT NEW.date
  OR OLD.role IS NOT NEW.role
  OR OLD.text IS NOT NEW.text
  OR OLD.image_paths IS NOT NEW.image_paths
  OR OLD.api_content IS NOT NEW.api_content
  OR OLD.awaiting_reply IS NOT NEW.awaiting_reply
  OR OLD.created_at IS NOT NEW.created_at
  OR OLD.chat_id IS NOT NEW.chat_id
  OR OLD.reply_failure IS NOT NEW.reply_failure
  OR OLD.proposal_resolution IS NOT NEW.proposal_resolution
  OR OLD.ai_model IS NOT NEW.ai_model
  OR OLD.prompt_version IS NOT NEW.prompt_version
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('message', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_message_delete
AFTER DELETE ON message
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('message', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_chat_action_insert
AFTER INSERT ON chat_action
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('chat_action', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_chat_action_update
AFTER UPDATE ON chat_action
WHEN OLD.message_id IS NOT NEW.message_id
  OR OLD.type IS NOT NEW.type
  OR OLD.payload IS NOT NEW.payload
  OR OLD.state IS NOT NEW.state
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('chat_action', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_chat_action_delete
AFTER DELETE ON chat_action
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('chat_action', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_my_food_insert
AFTER INSERT ON my_food
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('my_food', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_my_food_update
AFTER UPDATE ON my_food
WHEN OLD.data IS NOT NEW.data
  OR OLD.updated_at IS NOT NEW.updated_at
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('my_food', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_my_food_delete
AFTER DELETE ON my_food
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('my_food', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_usage_log_insert
AFTER INSERT ON usage_log
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('usage_log', NEW.uid, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_usage_log_update
AFTER UPDATE ON usage_log
WHEN OLD.created_at IS NOT NEW.created_at
  OR OLD.purpose IS NOT NEW.purpose
  OR OLD.date IS NOT NEW.date
  OR OLD.model IS NOT NEW.model
  OR OLD.input_tokens IS NOT NEW.input_tokens
  OR OLD.output_tokens IS NOT NEW.output_tokens
  OR OLD.cache_creation_tokens IS NOT NEW.cache_creation_tokens
  OR OLD.cache_read_tokens IS NOT NEW.cache_read_tokens
  OR OLD.stop_reason IS NOT NEW.stop_reason
  OR OLD.request_id IS NOT NEW.request_id
  OR OLD.route IS NOT NEW.route
  OR OLD.prompt_version IS NOT NEW.prompt_version
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('usage_log', NEW.uid, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_usage_log_delete
AFTER DELETE ON usage_log
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('usage_log', OLD.uid, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_sync_setting_insert
AFTER INSERT ON sync_setting
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('settings', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_sync_setting_update
AFTER UPDATE ON sync_setting
WHEN OLD.data IS NOT NEW.data
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('settings', NEW.id, 'upsert', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
-- next statement
CREATE TRIGGER IF NOT EXISTS sync_sync_setting_delete
AFTER DELETE ON sync_setting
BEGIN
  UPDATE sync_clock SET last_change = max(last_change + 1, CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1;
  INSERT INTO sync_outbox (table_name, row_id, operation, changed_at)
  VALUES ('settings', OLD.id, 'delete', (SELECT last_change FROM sync_clock WHERE id = 1))
  ON CONFLICT(table_name, row_id) DO UPDATE SET operation = excluded.operation, changed_at = excluded.changed_at;
END;
