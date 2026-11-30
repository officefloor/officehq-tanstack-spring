-- A proof has a kind, receipt or photo: the count of each kind a claim has (proofs stays the total).
ALTER TABLE claim ADD COLUMN proofs_receipt INT DEFAULT 0 NOT NULL;
ALTER TABLE claim ADD COLUMN proofs_photo INT DEFAULT 0 NOT NULL;
-- A proof added before kinds existed was a receipt.
UPDATE claim SET proofs_receipt = proofs;
-- The sheet's proof kinds: a comma separated list of kinds; while set, a claim above the proof
-- threshold needs at least one proof of each before it is settled or approved. Null: none. Not dated.
ALTER TABLE sheet ADD COLUMN proof_kinds VARCHAR(100);
-- Altering a table re-creates its history trigger against the table being rebuilt (see V71/V85).
DROP TRIGGER sheet_history;
CREATE TRIGGER sheet_history AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
DROP TRIGGER claim_history;
CREATE TRIGGER claim_history AFTER INSERT, UPDATE, DELETE ON claim FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
