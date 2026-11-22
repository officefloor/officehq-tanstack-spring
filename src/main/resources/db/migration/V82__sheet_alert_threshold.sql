-- The alert threshold (blank: off), not dated: a person whose due-total crosses above it writes ALERT.
ALTER TABLE sheet ADD COLUMN alert_threshold DECIMAL(14, 2);
