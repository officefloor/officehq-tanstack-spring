-- A locked period: a steward has locked it, and while locked it cannot be reopened.
ALTER TABLE period ADD COLUMN locked BOOLEAN NOT NULL DEFAULT FALSE;
