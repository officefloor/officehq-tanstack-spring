-- Review SLA in days (null: none), not dated: a claim in REVIEW whose review day (the sheet's today
-- when it went to REVIEW, kept in its status log) plus these days is before the sheet's today is late.
ALTER TABLE sheet ADD COLUMN review_sla INTEGER;
