CREATE EXTENSION IF NOT EXISTS pgcrypto;

ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS hashed_token VARCHAR(128);
ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS revoked_at TIMESTAMP;
ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS declined_at TIMESTAMP;
ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS last_sent_at TIMESTAMP;
ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS resend_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE organization_invites ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

UPDATE organization_invites
SET hashed_token = encode(digest(token, 'sha256'), 'hex')
WHERE hashed_token IS NULL AND token IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_organization_invites_hashed_token
    ON organization_invites (hashed_token)
    WHERE hashed_token IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_organization_invites_tenant_status_email
    ON organization_invites (tenant_id, status, lower(email));

CREATE UNIQUE INDEX IF NOT EXISTS idx_organization_invites_one_pending_per_email
    ON organization_invites (tenant_id, lower(email))
    WHERE status = 'PENDING';

ALTER TABLE organization_invites ALTER COLUMN token DROP NOT NULL;

ALTER TABLE memberships ADD COLUMN IF NOT EXISTS removed_at TIMESTAMP;
ALTER TABLE memberships ADD COLUMN IF NOT EXISTS created_by_invitation_id UUID REFERENCES organization_invites(id);
