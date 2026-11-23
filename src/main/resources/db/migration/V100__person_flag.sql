-- A steward's flag on a person: a reason and the last day it is in force (null: no flag).
ALTER TABLE person ADD COLUMN flag_reason VARCHAR(1000);
ALTER TABLE person ADD COLUMN flag_until DATE;
