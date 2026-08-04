-- Analytics module support tables.
-- These back real, queryable metrics (no hardcoded numbers in the app layer).

-- Recurring plan pricing used to compute MRR / ARR from live subscriptions.
CREATE TABLE plan_prices (
    plan VARCHAR(50) PRIMARY KEY,
    monthly_price_cents BIGINT NOT NULL DEFAULT 0
);

INSERT INTO plan_prices (plan, monthly_price_cents) VALUES
    ('STARTER', 2900),
    ('PRO', 9900),
    ('BUSINESS', 24900),
    ('ENTERPRISE', 99900)
ON CONFLICT (plan) DO NOTHING;

-- Individual payment/invoice events. Backs the revenue trend chart and
-- total-revenue statistic (actual collected revenue, distinct from MRR
-- which is a run-rate derived from active subscriptions).
CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    subscription_id UUID REFERENCES subscriptions(id) ON DELETE SET NULL,
    amount_cents BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'usd',
    status VARCHAR(50) NOT NULL DEFAULT 'SUCCEEDED',
    description VARCHAR(500),
    created_at TIMESTAMP DEFAULT NOW()
);

CREATE INDEX idx_payments_tenant_created ON payments (tenant_id, created_at);
CREATE INDEX idx_payments_status ON payments (tenant_id, status);

-- Login/session activity. Backs Login Activity, Daily/Monthly Active Users,
-- Active Sessions, and Most Active Users.
CREATE TABLE login_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    session_id VARCHAR(100),
    success BOOLEAN NOT NULL DEFAULT TRUE,
    ip_address VARCHAR(100),
    user_agent TEXT,
    logged_out_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT NOW()
);

CREATE INDEX idx_login_events_tenant_created ON login_events (tenant_id, created_at);
CREATE INDEX idx_login_events_tenant_user ON login_events (tenant_id, user_id);
CREATE INDEX idx_login_events_active_session ON login_events (tenant_id, logged_out_at)
    WHERE logged_out_at IS NULL;

-- Per-request API telemetry. Backs API Usage chart, Top API Consumers table,
-- and the total API request count statistic.
CREATE TABLE api_request_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    api_key_id UUID REFERENCES api_keys(id) ON DELETE SET NULL,
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    endpoint VARCHAR(500) NOT NULL,
    http_method VARCHAR(20) NOT NULL,
    status_code INTEGER NOT NULL,
    response_time_ms INTEGER NOT NULL,
    created_at TIMESTAMP DEFAULT NOW()
);

CREATE INDEX idx_api_request_logs_tenant_created ON api_request_logs (tenant_id, created_at);
CREATE INDEX idx_api_request_logs_api_key ON api_request_logs (tenant_id, api_key_id);
CREATE INDEX idx_api_request_logs_status ON api_request_logs (tenant_id, status_code);

-- Point-in-time storage usage snapshots per tenant. Backs the Storage Usage
-- statistic without needing to scan blob storage on every dashboard load.
CREATE TABLE storage_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    bytes_used BIGINT NOT NULL DEFAULT 0,
    recorded_at TIMESTAMP DEFAULT NOW()
);

CREATE INDEX idx_storage_snapshots_tenant_recorded ON storage_snapshots (tenant_id, recorded_at DESC);
