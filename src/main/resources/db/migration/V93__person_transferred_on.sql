-- The sheet-today (of the sheet they arrived on) of a person's last transfer; null: never transferred.
ALTER TABLE person ADD COLUMN transferred_on DATE;
