-- The sheet's floor: a claim's live due is at least it (two decimals). A settled claim's frozen
-- figure, a stated claim's bound figure and a closed period's fixed total keep what they had.
ALTER TABLE sheet ADD COLUMN due_floor DECIMAL(19, 2) DEFAULT 1.00 NOT NULL;
