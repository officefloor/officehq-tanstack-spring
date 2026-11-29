-- A plan may name one of its sheet's descendants: its claims are then generated for the person of the same name on
-- that sheet, by that sheet's rules. Null: the plan's own sheet and person.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(200);
