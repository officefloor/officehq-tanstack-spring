-- Who last edited a claim (through its form or its row's amount entry); null until it is edited.
-- Like its opener, the user who last edited a claim may not settle or approve it.
ALTER TABLE claim ADD COLUMN last_edited_by VARCHAR(100);
