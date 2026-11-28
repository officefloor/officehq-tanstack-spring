-- Whether a steward waived the claim's late charge (CLAIM_WAIVED written); a waived claim bears no late charge.
ALTER TABLE claim ADD COLUMN waived BOOLEAN DEFAULT FALSE NOT NULL;
