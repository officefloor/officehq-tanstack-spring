-- The signed-in user who last edited the claim (through its form or its row's amount entry); null
-- for a claim never edited. Like its opener, that user may not settle or approve it.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(255);
