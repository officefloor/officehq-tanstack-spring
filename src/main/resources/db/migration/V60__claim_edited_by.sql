-- Who last edited a claim (claim form or the row's amount): four eyes, that user may not also
-- settle or approve it. NULL for a claim never edited since it was added.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(100);
