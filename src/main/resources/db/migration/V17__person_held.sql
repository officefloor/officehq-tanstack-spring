-- A person on hold: while held, their OPEN claims count in no live total (settled ones still do).
ALTER TABLE person ADD COLUMN held BOOLEAN DEFAULT FALSE NOT NULL;
