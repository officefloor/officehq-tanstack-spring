-- The sheet's parent when the snapshot was taken, so an as-of view of a tree finds the sheets that
-- were its children on the date shown.
ALTER TABLE sheet_snapshot ADD COLUMN parent_id VARCHAR(100);
CREATE INDEX sheet_snapshot_parent ON sheet_snapshot (parent_id);
