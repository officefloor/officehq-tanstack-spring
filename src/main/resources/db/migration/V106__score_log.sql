-- The sheet's score log switch (not dated): while on, changing the sheet's today writes a SCORE line per
-- person, in list order, before the SNAPSHOT lines of the day being left.
ALTER TABLE sheet ADD COLUMN score_log BOOLEAN NOT NULL DEFAULT FALSE;
