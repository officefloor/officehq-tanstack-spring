-- Claims are listed newest first by list_seq, not by id: a claim moved to another person takes a
-- new place, so it is listed as that person's newest claim whatever its date. Every claim takes its
-- place from claim_list_seq when added (and again when moved); existing claims keep their id's order.
ALTER TABLE claim ADD COLUMN list_seq BIGINT;
UPDATE claim SET list_seq = id;
ALTER TABLE claim ALTER COLUMN list_seq SET NOT NULL;
CREATE SEQUENCE claim_list_seq;
