-- The sheet's crews: a name (trimmed, at most once on a sheet) and a lead, a person of the sheet;
-- and their members, each a person of the sheet at most once a crew (never its lead).
CREATE TABLE crew (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id       VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name           VARCHAR(200) NOT NULL,
    lead_person_id BIGINT       NOT NULL REFERENCES person (id),
    CONSTRAINT crew_sheet_name UNIQUE (sheet_id, name)
);
CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    crew_id   BIGINT       NOT NULL REFERENCES crew (id),
    person_id BIGINT       NOT NULL REFERENCES person (id),
    CONSTRAINT crew_member_once UNIQUE (crew_id, person_id)
);
