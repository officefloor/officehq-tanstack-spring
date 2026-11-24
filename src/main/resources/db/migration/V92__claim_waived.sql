-- Whether a steward has waived the claim's late charge: a waived claim bears no late charge.
ALTER TABLE claim ADD COLUMN waived BOOLEAN NOT NULL DEFAULT FALSE;
