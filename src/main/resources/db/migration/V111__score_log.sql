-- The score log switch, not dated: while on, changing the sheet's today audits a SCORE line per
-- person (their score on the day being left) before the SNAPSHOT lines.
ALTER TABLE sheet ADD COLUMN score_log BOOLEAN DEFAULT FALSE NOT NULL;
