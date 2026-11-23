-- A person's own terms in days, or null when the person has none (their grade's, else the sheet's,
-- terms apply). A claim's due-by is fixed when it is created, from the person's own terms first.
ALTER TABLE person ADD COLUMN terms INT;
