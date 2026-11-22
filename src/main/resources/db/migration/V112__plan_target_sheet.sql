-- A plan may name one of its sheet's descendants: its claims are then made on that sheet, for the
-- person of the same name there. Null for a plan whose claims are made on its own sheet.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(100);
