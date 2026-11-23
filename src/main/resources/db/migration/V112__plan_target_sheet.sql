-- A plan may name one of its sheet's descendants: its claims are then made on that sheet, for the
-- person there of the same name as the plan's person. Null: made on the plan's own sheet.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(200);
