-- The sheet's crews: a name (trimmed, once per sheet, not blank) and a lead from the sheet's people;
-- and members, each a person on the sheet once per crew (never the crew's lead). People are not
-- foreign keys: one who leaves the sheet (transferred, merged away) is skipped when crews are listed.
CREATE TABLE crew (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(200) NOT NULL,
    lead_id   BIGINT       NOT NULL,
    CONSTRAINT crew_once UNIQUE (sheet_id, name)
);
CREATE TRIGGER crew_history AFTER INSERT, UPDATE, DELETE ON crew FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    crew_id   BIGINT       NOT NULL REFERENCES crew (id),
    person_id BIGINT       NOT NULL,
    CONSTRAINT crew_member_once UNIQUE (crew_id, person_id)
);
CREATE TRIGGER crew_member_history AFTER INSERT, UPDATE, DELETE ON crew_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
