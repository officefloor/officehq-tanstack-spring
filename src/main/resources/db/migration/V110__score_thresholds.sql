-- Score thresholds, whole numbers (null: blank), not dated: while both are set each person shows a
-- band, HIGH at or above score_high, MID at or above score_mid, else LOW.
ALTER TABLE sheet ADD COLUMN score_mid INTEGER;
ALTER TABLE sheet ADD COLUMN score_high INTEGER;
