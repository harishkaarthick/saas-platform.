-- Introduces Account (identity) and Membership (account <-> tenant/"workspace" join,
-- carries role) as described in the Account/Workspace/Membership refactor brief.
--
-- Design note: the existing `users` table is NOT dropped or altered here. Every other
-- tenant-scoped table (tickets, organization_invites, audit_logs, api_keys, ai_jobs,
-- attachments, notifications, outbox_events, subscriptions, usage_records, etc.) has
-- foreign keys pointing at users.id and stays completely unchanged. To avoid a
-- big-bang rewrite of every one of those FKs, each Membership is linked to a "shadow"
-- row in `users` (one users row per account+tenant pair, same as today) via
-- memberships.user_id. That users row remains the thing ticket assignment, invited_by,
-- created_by, audit actor, etc. point at - it just stops being the login/identity
-- record. Account is the new login/identity record; Membership is the source of truth
-- for role and workspace membership.
--
-- This keeps Steps 1-7 purely additive: nothing existing is dropped until Step 8.

CREATE TABLE accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    first_name VARCHAR(255),
    last_name VARCHAR(255),
    username VARCHAR(255),
    phone VARCHAR(50),
    avatar_url VARCHAR(500),
    timezone VARCHAR(100),
    language VARCHAR(20),
    theme VARCHAR(20),
    email_verified BOOLEAN NOT NULL DEFAULT false,
    mfa_enabled BOOLEAN NOT NULL DEFAULT false,
    notification_preferences TEXT,
    last_login_at TIMESTAMP,
    locked_at TIMESTAMP,
    suspended_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT accounts_email_unique UNIQUE (email)
);

CREATE TABLE memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    -- shadow row in `users` for this specific account+tenant pair; existing
    -- tenant-scoped tables keep pointing at users.id via their own FKs.
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(50) NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMP NOT NULL DEFAULT now(),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT memberships_account_tenant_unique UNIQUE (account_id, tenant_id),
    CONSTRAINT memberships_user_unique UNIQUE (user_id)
);

CREATE INDEX idx_memberships_account ON memberships (account_id);
CREATE INDEX idx_memberships_tenant ON memberships (tenant_id);

-- Backfill: one account per distinct email in `users` today. This assumes emails
-- are already unique per current `users` table (true today: users.email is unique
-- per tenant but this backfill collapses same-email-across-tenants users into a
-- single Account, which is the whole point of the refactor). If duplicate emails
-- exist across tenants with different password hashes, the first row (by
-- created_at) wins and the rest link into the same Account via Membership.
INSERT INTO accounts (id, email, password_hash, first_name, last_name, username,
                       phone, avatar_url, timezone, language, theme,
                       email_verified, mfa_enabled, notification_preferences,
                       last_login_at, locked_at, suspended_at, created_at, updated_at)
SELECT DISTINCT ON (lower(email))
       gen_random_uuid(), lower(email), password_hash, first_name, last_name, username,
       phone, avatar_url, timezone, language, theme,
       email_verified, mfa_enabled, notification_preferences,
       last_login_at, locked_at, suspended_at, created_at, updated_at
FROM users
ORDER BY lower(email), created_at ASC;

INSERT INTO memberships (account_id, tenant_id, user_id, role, status, joined_at, created_at, updated_at)
SELECT a.id, u.tenant_id, u.id, u.role::text, u.status::text, u.created_at, u.created_at, u.updated_at
FROM users u
JOIN accounts a ON a.email = lower(u.email);
