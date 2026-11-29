-- A steward may waive an OPEN or PENDING claim's late charge: from then on it bears none.
ALTER TABLE claim ADD COLUMN waived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE asof_claim ADD COLUMN waived BOOLEAN NOT NULL DEFAULT FALSE;
