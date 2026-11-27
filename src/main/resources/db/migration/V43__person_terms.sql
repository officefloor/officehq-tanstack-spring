-- A person's own terms (days); none: their grade's, else the sheet's. A claim's due-by is fixed at
-- creation from the first of the person's terms, their grade's terms and the sheet's terms.
ALTER TABLE person ADD COLUMN terms INT;
