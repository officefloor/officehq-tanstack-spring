-- A claim's external reference (none: no reference); unique on its sheet without regard to case.
ALTER TABLE claim ADD COLUMN ref VARCHAR(120);
