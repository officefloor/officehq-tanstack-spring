-- Who last edited a claim: the user who last saved it through the claim form or the row's amount
-- entry; null for a claim never edited. Like its opener, that user cannot settle or approve it.
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(200);
