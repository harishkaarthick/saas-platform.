ALTER TABLE tenants
    ADD COLUMN IF NOT EXISTS billing_email VARCHAR(255),
    ADD COLUMN IF NOT EXISTS settings JSONB NOT NULL DEFAULT '{}'::jsonb;

CREATE TABLE IF NOT EXISTS workspace_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL UNIQUE REFERENCES tenants(id) ON DELETE CASCADE,
    notification_email_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    notification_digest_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    default_ticket_routing VARCHAR(100) NOT NULL DEFAULT 'round_robin',
    brand_color VARCHAR(50) NOT NULL DEFAULT '#6366f1',
    theme VARCHAR(50) NOT NULL DEFAULT 'system',
    timezone VARCHAR(100) NOT NULL DEFAULT 'UTC',
    support_sender VARCHAR(255) NOT NULL DEFAULT 'support@example.com',
    data_retention_days INTEGER NOT NULL DEFAULT 365,
    created_at TIMESTAMP DEFAULT NOW(),
    updated_at TIMESTAMP DEFAULT NOW()
);
