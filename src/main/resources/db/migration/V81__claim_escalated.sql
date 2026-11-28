-- Whether a claim has been escalated (ESCALATE written); a claim is escalated at most once, ever.
ALTER TABLE claim ADD COLUMN escalated BOOLEAN DEFAULT FALSE NOT NULL;
