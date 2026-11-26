-- Whether a steward has waived the claim's late charge: it bears none from then on.
ALTER TABLE claim ADD COLUMN waived BOOLEAN DEFAULT FALSE NOT NULL;
