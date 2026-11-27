-- A sheet may name a parent sheet (a sheet id; none: no parent). It is not dated, and is not part of
-- the sheet's history: the as-of view shows the parent the sheet names now.
ALTER TABLE sheet ADD COLUMN parent_id VARCHAR(100);
