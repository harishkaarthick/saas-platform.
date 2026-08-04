-- Enterprise analytics upgrade: subscription lifecycle tracking for churn,
-- plus indexes that keep the new aggregate queries fast at scale.

ALTER TABLE subscriptions
    ADD COLUMN IF NOT EXISTS canceled_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_subscriptions_tenant_status ON subscriptions (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_subscriptions_canceled_at ON subscriptions (tenant_id, canceled_at);

CREATE INDEX IF NOT EXISTS idx_tickets_tenant_status_created ON tickets (tenant_id, status, created_at);
CREATE INDEX IF NOT EXISTS idx_users_tenant_created ON users (tenant_id, created_at);

-- Keep updated_at current on every UPDATE without requiring every write path
-- (Stripe webhook, admin actions, etc.) to remember to set it manually.
CREATE OR REPLACE FUNCTION set_subscriptions_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    IF NEW.status IN ('canceled', 'CANCELED') AND OLD.status NOT IN ('canceled', 'CANCELED') THEN
        NEW.canceled_at = COALESCE(NEW.canceled_at, NOW());
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_subscriptions_updated_at ON subscriptions;
CREATE TRIGGER trg_subscriptions_updated_at
    BEFORE UPDATE ON subscriptions
    FOR EACH ROW
    EXECUTE FUNCTION set_subscriptions_updated_at();