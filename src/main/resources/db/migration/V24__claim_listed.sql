-- Where a claim stands in its person's list: claims are listed newest first by this key. A new claim takes the next
-- value; a claim moved to another person takes the next value too, so it is listed as that person's newest claim
-- whatever its date.
CREATE SEQUENCE claim_listed_seq START WITH 1;
ALTER TABLE claim ADD COLUMN listed BIGINT DEFAULT NEXT VALUE FOR claim_listed_seq NOT NULL;
CREATE INDEX claim_sheet_listed ON claim (sheet_id, listed);
