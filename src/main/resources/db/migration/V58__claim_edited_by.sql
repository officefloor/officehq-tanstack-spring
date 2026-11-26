-- The user who last edited the claim (its form or its row's amount entry); null while never edited.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(200);
