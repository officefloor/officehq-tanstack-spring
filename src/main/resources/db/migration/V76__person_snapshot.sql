-- A person's snapshot lines: when the sheet's today changes, one row per person on the sheet
-- records their due-total as it stood on the day being left, in the order they were written.
-- The due-total is kept as shown (e.g. 1.00, or n/a). A person merged or transferred away keeps no
-- lines on the screen (their rows stay, unreferenced), so there is no reference to person.
CREATE TABLE person_snapshot (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL,
    snapshot_day DATE         NOT NULL,
    due_total  VARCHAR(40)  NOT NULL
);
CREATE INDEX person_snapshot_sheet ON person_snapshot (sheet_id, person_id);

CREATE TRIGGER journal_person_snapshot AFTER INSERT, UPDATE, DELETE ON person_snapshot FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
