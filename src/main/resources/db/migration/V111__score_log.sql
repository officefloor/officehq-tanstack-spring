-- The score log switch (on or blank), not dated: while on, each change of the sheet's today writes
-- one SCORE line per person, with the score as it stood on the day being left.
ALTER TABLE sheet ADD COLUMN score_log BOOLEAN NOT NULL DEFAULT FALSE;
