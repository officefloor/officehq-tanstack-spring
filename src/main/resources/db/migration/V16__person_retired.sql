-- A person can be retired from a date. A person with the date set counts as retired at once,
-- whatever the date; no claim dated after it can be added or edited (enforced by the service).
ALTER TABLE person ADD COLUMN retired_from DATE;
