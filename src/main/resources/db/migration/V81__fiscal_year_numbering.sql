-- Sheet-wide numbering restarts each fiscal year: a claim opened (outside period numbering) takes
-- "FY<yyyy>-<n>", counting from 1 within the fiscal year of the date that places it in a period (its
-- due-by), the count shared across the sheet's tree. A sheet's last number in each fiscal year is kept
-- as a claim_sequence row with period_id null and fiscal_year set (fiscal_year null: a period sequence,
-- as before). Numbers already given stay.
ALTER TABLE claim_sequence ADD COLUMN fiscal_year INTEGER;
