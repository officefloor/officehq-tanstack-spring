-- A sheet's crews: a trimmed name, each on the sheet at most once, with a lead chosen from the sheet's people.
CREATE TABLE crew (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(200) NOT NULL,
    lead_id   BIGINT       NOT NULL,
    CONSTRAINT crew_unique UNIQUE (sheet_id, name)
);

-- A crew's members: people on the same sheet, each in a crew at most once (never its lead).
CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200) NOT NULL REFERENCES sheet (id),
    crew_id   BIGINT       NOT NULL REFERENCES crew (id),
    person_id BIGINT       NOT NULL,
    CONSTRAINT crew_member_once UNIQUE (crew_id, person_id)
);
CREATE INDEX crew_member_crew ON crew_member (crew_id);
