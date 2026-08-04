-- The original (tenant_id, email, status) unique constraint meant only ONE
-- invite row could ever exist per tenant/email for a given status, including
-- terminal states like REVOKED, ACCEPTED, and EXPIRED. Since invites can
-- legitimately be created, revoked, and re-created for the same email many
-- times over a workspace's lifetime, this caused duplicate-key (23505)
-- errors as soon as a second invite for the same tenant/email was revoked.
--
-- The real invariant we want is: only one PENDING invite per tenant/email at
-- a time. Historical REVOKED/ACCEPTED/EXPIRED rows should be allowed to
-- accumulate freely. We enforce this with a partial unique index instead of
-- a table-wide unique constraint.

ALTER TABLE organization_invites
    DROP CONSTRAINT IF EXISTS organization_invites_tenant_id_email_status_key;

CREATE UNIQUE INDEX IF NOT EXISTS idx_organization_invites_pending_unique
    ON organization_invites (tenant_id, email)
    WHERE status = 'PENDING';
