-- A claim's external reference: trimmed as typed; none when blank. Unique on its sheet, ignoring case.
ALTER TABLE claim ADD COLUMN external_ref VARCHAR(200);
