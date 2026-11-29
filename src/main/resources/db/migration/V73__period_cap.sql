-- A period may cap the number of open (OPEN or PENDING) claims each person has in it; null: no cap.
ALTER TABLE period ADD COLUMN open_cap INT;
