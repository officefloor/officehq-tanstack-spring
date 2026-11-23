-- The sheet's floor (two decimals): a claim's live due is at least it. It starts at 1.00. A
-- settled claim's frozen figure, a statement-bound figure and a closed period's fixed total keep
-- what they were when fixed.
ALTER TABLE sheet ADD COLUMN due_floor DECIMAL(14, 2) DEFAULT 1.00 NOT NULL;
