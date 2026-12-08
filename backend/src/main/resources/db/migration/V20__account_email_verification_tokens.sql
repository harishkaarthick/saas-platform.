-- Existing accounts were allowed to sign in before verification was enforced.
-- Preserve access for those accounts while requiring verification for new signups.
UPDATE accounts SET email_verified = TRUE WHERE email_verified = FALSE;
UPDATE users SET email_verified = TRUE
WHERE id IN (SELECT user_id FROM memberships);

CREATE TABLE account_email_verification_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    used_at TIMESTAMPTZ
);

CREATE INDEX idx_account_email_verification_active
    ON account_email_verification_tokens (account_id, expires_at)
    WHERE used_at IS NULL;
