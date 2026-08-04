-- Billing module production hardening: subscription lifecycle, invoices, payment methods.

-- 1. Subscription lifecycle columns -----------------------------------------------------------
ALTER TABLE subscriptions
    ADD COLUMN IF NOT EXISTS trial_end TIMESTAMP,
    ADD COLUMN IF NOT EXISTS trial_warning_sent_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS canceled_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS ended_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS past_due_since TIMESTAMP,
    ADD COLUMN IF NOT EXISTS grace_period_end TIMESTAMP,
    ADD COLUMN IF NOT EXISTS billing_interval VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    ADD COLUMN IF NOT EXISTS pending_plan VARCHAR(50),
    ADD COLUMN IF NOT EXISTS pending_plan_effective_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS default_payment_method_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT NOW();

-- Normalize any legacy free-text statuses onto the fixed lifecycle vocabulary used by the app.
UPDATE subscriptions SET status = 'ACTIVE' WHERE status IS NULL OR upper(status) NOT IN
    ('TRIAL','ACTIVE','PAST_DUE','UNPAID','CANCELED','EXPIRED');
UPDATE subscriptions SET status = upper(status);

CREATE INDEX IF NOT EXISTS idx_subscriptions_status ON subscriptions(status);
CREATE INDEX IF NOT EXISTS idx_subscriptions_stripe_subscription_id ON subscriptions(stripe_subscription_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_subscriptions_tenant ON subscriptions(tenant_id);

-- 2. Invoices -----------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS invoices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    subscription_id UUID REFERENCES subscriptions(id) ON DELETE SET NULL,
    stripe_invoice_id VARCHAR(255) NOT NULL,
    stripe_customer_id VARCHAR(255),
    invoice_number VARCHAR(100),
    amount_due BIGINT NOT NULL DEFAULT 0,
    amount_paid BIGINT NOT NULL DEFAULT 0,
    tax BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(10) NOT NULL DEFAULT 'usd',
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    hosted_invoice_url TEXT,
    invoice_pdf_url TEXT,
    payment_method_summary VARCHAR(100),
    due_date TIMESTAMP,
    paid_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_invoices_stripe_invoice_id UNIQUE (stripe_invoice_id)
);

CREATE INDEX IF NOT EXISTS idx_invoices_tenant_id ON invoices(tenant_id);
CREATE INDEX IF NOT EXISTS idx_invoices_status ON invoices(status);
CREATE INDEX IF NOT EXISTS idx_invoices_created_at ON invoices(created_at DESC);

-- 3. Payment methods -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS payment_methods (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    stripe_payment_method_id VARCHAR(255) NOT NULL,
    brand VARCHAR(30),
    last4 VARCHAR(4),
    exp_month INTEGER,
    exp_year INTEGER,
    card_holder VARCHAR(255),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    removed_at TIMESTAMP,
    CONSTRAINT uq_payment_methods_stripe_id UNIQUE (stripe_payment_method_id)
);

CREATE INDEX IF NOT EXISTS idx_payment_methods_tenant_id ON payment_methods(tenant_id);

-- 4. Processed webhook events: add source table for observability/retry safety ------------------
ALTER TABLE processed_events
    ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    ADD COLUMN IF NOT EXISTS error_message TEXT;

-- 5. Usage snapshot per billing cycle, so "usage resets on renewal" is auditable -----------------
CREATE TABLE IF NOT EXISTS usage_cycle_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    cycle_start TIMESTAMP NOT NULL,
    cycle_end TIMESTAMP NOT NULL,
    usage_type VARCHAR(100) NOT NULL,
    quantity BIGINT NOT NULL DEFAULT 0,
    computed_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_usage_cycle_snapshot UNIQUE (tenant_id, cycle_start, usage_type)
);

CREATE INDEX IF NOT EXISTS idx_usage_cycle_tenant ON usage_cycle_snapshots(tenant_id);
