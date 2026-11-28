-- A claim's edit lock: the user whose editor is open on it and the sheet's today when they opened it. The lock holds
-- only while the sheet's today is that date; it is released when the editor is saved or cancelled.
ALTER TABLE claim ADD COLUMN locked_by VARCHAR(200);
ALTER TABLE claim ADD COLUMN locked_on DATE;
