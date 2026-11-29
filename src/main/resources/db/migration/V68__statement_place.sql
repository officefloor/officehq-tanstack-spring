-- A statement's place in its person's list (oldest first, by place, then id). Statements taken are placed 0; those a
-- person receives from another merged into them are placed before their own, keeping their order, so a person's last
-- statement stays their own (or, having none, becomes the other's).
ALTER TABLE statement ADD COLUMN place BIGINT DEFAULT 0 NOT NULL;
