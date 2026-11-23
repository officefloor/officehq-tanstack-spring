-- A period's cap on the open claims each person may have in it (OPEN or PENDING, by due-by);
-- null: no cap.
ALTER TABLE period ADD COLUMN claim_cap INT;
