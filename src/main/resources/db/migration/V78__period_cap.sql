-- A period may cap the number of OPEN or PENDING claims each person has in it; null: no cap.
ALTER TABLE period ADD COLUMN claim_cap INTEGER;
