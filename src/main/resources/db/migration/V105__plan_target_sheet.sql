-- A plan may name one of its sheet's descendants: its claims are then generated on that sheet, for
-- the person of the same name there (none when there is no such person), by that sheet's rules.
-- Null: the plan's claims are made on its own sheet, for its own person.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(100);
