-- A claim's external reference (surrounding spaces removed); null when none. Unique on its sheet,
-- comparing without regard to case (checked by the claim service).
ALTER TABLE claim ADD COLUMN ext_ref VARCHAR(1000);
