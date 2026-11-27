-- Who last edited a claim (through its editor or the row's amount entry); like its opener, that user
-- may not settle or approve it. None for a claim never edited.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(100);
