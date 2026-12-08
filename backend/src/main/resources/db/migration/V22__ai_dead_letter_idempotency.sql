-- Dead-letter messages are unique per tenant. Scope the key to the tenant so
-- independently scoped job IDs cannot suppress one another.
CREATE UNIQUE INDEX uq_ai_dead_letter_jobs_tenant_original_job
    ON ai_dead_letter_jobs (tenant_id, original_job_id);
