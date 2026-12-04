-- A person's place in the sheet's list (smallest first): new people go to the end; moving a person
-- up or down swaps their place with the neighbour's.
ALTER TABLE person ADD COLUMN list_position BIGINT;
UPDATE person SET list_position = id;
ALTER TABLE person ALTER COLUMN list_position SET NOT NULL;
