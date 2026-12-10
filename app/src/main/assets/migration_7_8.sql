ALTER TABLE message ADD COLUMN ai_model TEXT;
ALTER TABLE message ADD COLUMN prompt_version TEXT;
ALTER TABLE usage_log ADD COLUMN prompt_version TEXT;
