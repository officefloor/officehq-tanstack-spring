-- A period may cap how many open (OPEN or PENDING) claims each person has in it; null for no cap.
ALTER TABLE period ADD COLUMN claim_cap INTEGER;
