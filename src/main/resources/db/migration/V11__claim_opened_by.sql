-- Who opened a claim (four eyes: that user may not also settle it). NULL while it is a draft, and
-- for claims opened before this was recorded.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(100);
