-- Per-user Analytics dashboard customization (widget visibility, order, size).
-- One row per (tenant, user); layout is a JSON array so new widgets can be
-- added later without another migration.

CREATE TABLE dashboard_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    layout JSONB NOT NULL DEFAULT '[]',
    updated_at TIMESTAMP DEFAULT NOW(),
    UNIQUE (tenant_id, user_id)
);

CREATE INDEX idx_dashboard_preferences_tenant_user ON dashboard_preferences (tenant_id, user_id);
