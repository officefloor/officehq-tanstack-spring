-- The sheet's floor: a claim's live due (worked out from a rate) is at least this. Figures already
-- fixed (settled, bound by a statement, a closed period's total) are not touched by it.
ALTER TABLE sheet ADD COLUMN floor DECIMAL(14, 2) DEFAULT 1.00 NOT NULL;
