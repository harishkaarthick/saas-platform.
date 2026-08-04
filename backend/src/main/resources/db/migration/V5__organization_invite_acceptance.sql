ALTER TABLE organization_invites
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMP;

UPDATE organization_invites
SET expires_at = COALESCE(expires_at, created_at + INTERVAL '7 days')
WHERE expires_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_organization_invites_token ON organization_invites (token);
