-- The sheet's alert threshold (two decimals; null: off; not dated). A person whose due-total goes from
-- at or below it (or none) to above it in a change writes an ALERT line after that change's rollup lines.
ALTER TABLE sheet ADD COLUMN alert_threshold DECIMAL(14, 2);
