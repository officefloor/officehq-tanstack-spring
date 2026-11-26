-- A claim's status: DRAFT, then OPEN, then SETTLED; a DRAFT or OPEN claim can be VOID.
ALTER TABLE claim ADD COLUMN status VARCHAR(20) DEFAULT 'DRAFT' NOT NULL;
