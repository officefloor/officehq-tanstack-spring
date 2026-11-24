-- The user who last edited a claim (saved its claim form or its row's amount entry); empty when
-- never edited. Four eyes: like its opener, that user may not settle or approve it.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(100);
