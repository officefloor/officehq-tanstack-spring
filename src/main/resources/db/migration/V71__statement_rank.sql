-- Where a statement stands among its person's statements (the last is the highest): none stands at its
-- id. Statements that come with a merge or a transfer stand before the receiving person's own.
ALTER TABLE statement ADD COLUMN rank_at BIGINT;
