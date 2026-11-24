-- The sheet's today on which the claim went to REVIEW (its review day); none if never.
ALTER TABLE claim ADD COLUMN review_on DATE;
