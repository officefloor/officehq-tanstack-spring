-- A plan may name one of its sheet's descendants (a sheet down the parent chain): its claims are then
-- made for the person of the same name on that sheet, by that sheet's rules. Empty: its own sheet.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(100);
