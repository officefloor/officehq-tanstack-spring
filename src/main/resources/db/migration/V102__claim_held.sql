-- Whether the claim is held: while OPEN or PENDING and not bound by a statement it leaves every live total.
ALTER TABLE claim ADD COLUMN held BOOLEAN DEFAULT FALSE NOT NULL;
