-- A period's cap on the number of open (OPEN or PENDING) claims a person may have in it (null: none).
ALTER TABLE period ADD COLUMN claim_cap INT;
