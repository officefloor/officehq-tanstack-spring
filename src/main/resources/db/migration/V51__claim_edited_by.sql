-- Who last edited the claim (through the claim form or the row's amount entry): the signed-in name of the latest
-- saved edit; NULL while never edited. Like its opener, that user may not settle or approve the claim.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(200);
