-- A claim's place in its person's list (newest first): taken from this sequence when the claim is
-- added, and again when it is reassigned to another person, so it lists as their newest claim.
CREATE SEQUENCE claim_list_seq START WITH 1;
ALTER TABLE claim ADD COLUMN list_order BIGINT;
UPDATE claim SET list_order = id;
