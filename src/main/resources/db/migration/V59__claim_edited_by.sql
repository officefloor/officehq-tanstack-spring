-- Who last edited a claim (the claim form or the row's amount entry); null when never edited.
-- Like its opener, the last editor may not settle or approve it.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(200);
