-- The sheet's today on which a transferred person arrived (with origin_sheet); null for anyone else.
ALTER TABLE person ADD COLUMN origin_on DATE;

-- A statement left behind on the sheet its person was transferred from: kept (not listed, not counted) so that undoing
-- that transfer brings it back; dropped when the person next leaves for elsewhere, or is merged away.
ALTER TABLE statement ADD COLUMN away BOOLEAN DEFAULT FALSE NOT NULL;
