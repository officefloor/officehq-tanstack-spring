-- The sheet's floor: a claim's live due is at least this (two decimals). A settled claim's fixed
-- figure, a statement's bound figure and a closed period's total are not changed by it.
ALTER TABLE sheet ADD COLUMN due_floor DECIMAL(14, 2) DEFAULT 1.00 NOT NULL;
