-- The sheet's alert threshold (two decimals; null: off), not dated: a person whose due-total
-- crosses above it is audited with an ALERT line.
ALTER TABLE sheet ADD COLUMN alert_threshold DECIMAL(14, 2);
