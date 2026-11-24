-- A period's cap on open claims per person: how many OPEN or PENDING claims due by a day in it a
-- person may have before opening another is refused; null: no cap.
ALTER TABLE period ADD COLUMN claim_cap INT;
ALTER TABLE period ADD CONSTRAINT period_claim_cap CHECK (claim_cap IS NULL OR claim_cap > 0);
