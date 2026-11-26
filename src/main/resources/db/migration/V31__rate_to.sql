-- A rate may carry a to-date: it applies through that date (inclusive; none: until the grade's next
-- later-dated rate). A claim dated after it, with no later rate in force, has no rate.
ALTER TABLE rate ADD COLUMN to_date DATE;
