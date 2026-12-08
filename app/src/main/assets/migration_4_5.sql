-- MR-08: record why each request went to its model.
ALTER TABLE usage_log ADD COLUMN route TEXT;
