-- Whether the period is locked by a steward (PERIOD_LOCKED; PERIOD_UNLOCKED clears it): a locked
-- period cannot be reopened.
ALTER TABLE period ADD COLUMN locked BOOLEAN DEFAULT FALSE NOT NULL;
