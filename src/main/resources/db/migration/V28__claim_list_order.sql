-- A claim's place in its person's list (newest first): drawn from one sequence when the claim is
-- added and drawn again when it is reassigned, so a moved claim lists as its new person's newest.
CREATE SEQUENCE claim_list_seq START WITH 1;
ALTER TABLE claim ADD COLUMN list_order BIGINT;
UPDATE claim SET list_order = id;
ALTER TABLE claim ALTER COLUMN list_order SET NOT NULL;
-- claims already stored keep their order by id; new places come after every one of them
ALTER SEQUENCE claim_list_seq RESTART WITH 1000000000;
