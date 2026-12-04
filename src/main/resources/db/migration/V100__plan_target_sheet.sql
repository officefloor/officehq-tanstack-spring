-- The descendant sheet a plan makes its claims on (null: the plan's own sheet). The claims are
-- made for the person of the same name on that sheet, by that sheet's rules.
ALTER TABLE plan ADD COLUMN target_sheet_id VARCHAR(200) NULL;
