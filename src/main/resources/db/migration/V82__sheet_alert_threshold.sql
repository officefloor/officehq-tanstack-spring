-- The alert threshold (none: off): a person whose due-total rises above it is alerted; not dated.
ALTER TABLE sheet ADD COLUMN alert_threshold DECIMAL(14, 2);
