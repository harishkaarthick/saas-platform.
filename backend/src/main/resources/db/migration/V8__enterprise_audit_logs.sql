ALTER TABLE audit_logs
    ADD COLUMN IF NOT EXISTS actor_id UUID,
    ADD COLUMN IF NOT EXISTS actor_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS actor_email VARCHAR(255),
    ADD COLUMN IF NOT EXISTS actor_role VARCHAR(50),
    ADD COLUMN IF NOT EXISTS category VARCHAR(100),
    ADD COLUMN IF NOT EXISTS entity_name VARCHAR(500),
    ADD COLUMN IF NOT EXISTS endpoint VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS http_method VARCHAR(20),
    ADD COLUMN IF NOT EXISTS request_id VARCHAR(100),
    ADD COLUMN IF NOT EXISTS browser VARCHAR(100),
    ADD COLUMN IF NOT EXISTS operating_system VARCHAR(100),
    ADD COLUMN IF NOT EXISTS device_type VARCHAR(50),
    ADD COLUMN IF NOT EXISTS metadata JSONB,
    ADD COLUMN IF NOT EXISTS status VARCHAR(30) DEFAULT 'SUCCESS',
    ADD COLUMN IF NOT EXISTS failure_reason TEXT,
    ADD COLUMN IF NOT EXISTS execution_time BIGINT;

UPDATE audit_logs
SET actor_id = COALESCE(actor_id, user_id),
    status = COALESCE(status, 'SUCCESS')
WHERE actor_id IS NULL OR status IS NULL;

ALTER TABLE audit_logs ALTER COLUMN action TYPE VARCHAR(150);
ALTER TABLE audit_logs ALTER COLUMN ip_address TYPE VARCHAR(100);

CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at ON audit_logs (created_at);
CREATE INDEX IF NOT EXISTS idx_audit_logs_actor_id ON audit_logs (actor_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_action ON audit_logs (action);
CREATE INDEX IF NOT EXISTS idx_audit_logs_entity_type ON audit_logs (entity_type);
CREATE INDEX IF NOT EXISTS idx_audit_logs_status ON audit_logs (status);
CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_id ON audit_logs (tenant_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_created ON audit_logs (tenant_id, created_at DESC);
