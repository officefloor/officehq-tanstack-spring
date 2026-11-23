-- A claim's place in its person's list: claims are listed newest first by list_seq (descending).
-- A new claim takes the next value of claim_list_seq; a claim moved to another person takes a fresh
-- one, so it lists as that person's newest claim whatever its date. Existing claims keep their
-- order (by id), all below the values the sequence gives out.
CREATE SEQUENCE claim_list_seq START WITH 1;
ALTER TABLE claim ADD COLUMN list_seq BIGINT;
UPDATE claim SET list_seq = id - (SELECT COALESCE(MAX(id), 0) FROM claim) - 1;
ALTER TABLE claim ALTER COLUMN list_seq SET NOT NULL;
CREATE INDEX claim_sheet_list ON claim (sheet_id, list_seq);
