CREATE TABLE auth_refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    workspace_id VARCHAR(255),
    credential_version INTEGER NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    family_expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES auth_refresh_tokens(id)
);

CREATE INDEX idx_auth_refresh_account_active
    ON auth_refresh_tokens (account_id, expires_at)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_auth_refresh_family
    ON auth_refresh_tokens (family_id);

CREATE INDEX idx_auth_refresh_family_expiry
    ON auth_refresh_tokens (family_expires_at);
