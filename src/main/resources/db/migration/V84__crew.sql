-- The sheet's crews: a name (trimmed, one row per name) and a lead, a person on the sheet; and
-- their members, people on the sheet other than the lead, each in a crew at most once. A crew goes
-- with its lead, and a membership with its person, when the person leaves the sheet.
CREATE TABLE crew (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(200) NOT NULL,
    lead_id   BIGINT       NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    CONSTRAINT crew_unique UNIQUE (sheet_id, name)
);
CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    crew_id   BIGINT       NOT NULL REFERENCES crew (id) ON DELETE CASCADE,
    person_id BIGINT       NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    CONSTRAINT crew_member_unique UNIQUE (crew_id, person_id)
);
CREATE INDEX crew_member_sheet ON crew_member (sheet_id);
