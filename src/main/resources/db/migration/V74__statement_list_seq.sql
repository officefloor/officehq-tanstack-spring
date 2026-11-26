-- A person's statements are ordered by list_seq, not by id: statements that come to a person with a
-- merge or a transfer are placed before the receiving person's own, so the receiving person's last
-- statement stays theirs (or, having none, becomes the other's). Every statement takes its place from
-- statement_list_seq when taken; existing statements keep their id's order.
ALTER TABLE statement ADD COLUMN list_seq BIGINT;
UPDATE statement SET list_seq = id;
ALTER TABLE statement ALTER COLUMN list_seq SET NOT NULL;
CREATE SEQUENCE statement_list_seq START WITH 1000000000;
DROP INDEX statement_sheet;
CREATE INDEX statement_sheet ON statement (sheet_id, list_seq, id);
