-- A settled claim's due, fixed at the moment it was settled (the amount times its person's grade
-- rate then). Null while the claim is not settled, or when there was no rate to settle it at; such
-- a claim's due stays live.
ALTER TABLE claim ADD COLUMN settled_due DECIMAL(14, 2);
