ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS category VARCHAR(100) DEFAULT 'General',
    ADD COLUMN IF NOT EXISTS department VARCHAR(100) DEFAULT 'Support',
    ADD COLUMN IF NOT EXISTS customer_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS customer_email VARCHAR(255),
    ADD COLUMN IF NOT EXISTS organization_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS tags VARCHAR(1000) DEFAULT '',
    ADD COLUMN IF NOT EXISTS comment_count INTEGER DEFAULT 0,
    ADD COLUMN IF NOT EXISTS attachment_count INTEGER DEFAULT 0,
    ADD COLUMN IF NOT EXISTS unread BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS response_due_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS resolution_due_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

UPDATE tickets SET status = 'NEW' WHERE status IS NULL;
ALTER TABLE tickets ALTER COLUMN status SET DEFAULT 'NEW';

CREATE TABLE IF NOT EXISTS ticket_activities (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id VARCHAR(255) NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    ticket_id UUID NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    actor_id UUID REFERENCES users(id),
    action VARCHAR(100) NOT NULL,
    description TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_tickets_tenant_status_updated ON tickets (tenant_id, status, updated_at);
CREATE INDEX IF NOT EXISTS idx_tickets_tenant_search ON tickets (tenant_id, title, customer_name, customer_email);
CREATE INDEX IF NOT EXISTS idx_ticket_activities_ticket ON ticket_activities (ticket_id, created_at);
