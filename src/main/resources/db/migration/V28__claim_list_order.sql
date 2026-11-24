-- Where a claim is listed under its person: claims are listed newest first by this order. A claim
-- takes the sheet's next order when added, and again when it is reassigned to another person, so a
-- moved claim is listed as its new person's newest claim whatever its date.
ALTER TABLE claim ADD COLUMN list_order BIGINT;
UPDATE claim SET list_order = id;
ALTER TABLE claim ALTER COLUMN list_order SET NOT NULL;
CREATE INDEX claim_sheet_list_order ON claim (sheet_id, list_order);
