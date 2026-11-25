-- The sheet's crews: a name (once per sheet) and a lead, one of the sheet's people.
CREATE TABLE crew (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id        VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name            VARCHAR(100) NOT NULL,
    lead_person_id  BIGINT NOT NULL,
    CONSTRAINT crew_once UNIQUE (sheet_id, name)
);
CREATE INDEX crew_sheet ON crew (sheet_id);

-- A crew's members: a person at most once per crew (never its lead).
CREATE TABLE crew_member (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    crew_id    BIGINT NOT NULL REFERENCES crew (id),
    person_id  BIGINT NOT NULL,
    CONSTRAINT crew_member_once UNIQUE (crew_id, person_id)
);
CREATE INDEX crew_member_crew ON crew_member (crew_id);
