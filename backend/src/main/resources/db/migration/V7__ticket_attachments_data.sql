ALTER TABLE attachments
    ADD COLUMN IF NOT EXISTS file_data BYTEA;

CREATE INDEX IF NOT EXISTS idx_attachments_ticket_created ON attachments (ticket_id, created_at);
