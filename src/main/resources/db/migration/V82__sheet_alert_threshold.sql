-- Alert threshold: after a change, a person whose due-total went from at or below it (or none) to
-- above it is alerted (an ALERT audit line). Null (blank): off. Not dated.
ALTER TABLE sheet ADD COLUMN alert_threshold DECIMAL(17, 2);
