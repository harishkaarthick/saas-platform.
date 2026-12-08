-- Membership's Java enum uses USER for a regular workspace member. Earlier
-- migration defaults and seeded rows used MEMBER, which cannot be deserialized.
UPDATE memberships SET role = 'USER' WHERE role = 'MEMBER';
ALTER TABLE memberships ALTER COLUMN role SET DEFAULT 'USER';

-- Keep the tenant-scoped compatibility users rows aligned with the same enum.
UPDATE users SET role = 'USER' WHERE role = 'MEMBER';
