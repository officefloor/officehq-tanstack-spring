-- The sheet's crews: a name (surrounding spaces removed, on a sheet at most once) and a lead.
CREATE TABLE crew (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(100) NOT NULL REFERENCES sheet (id),
    name      VARCHAR(100) NOT NULL,
    lead_id   BIGINT       NOT NULL REFERENCES person (id),
    CONSTRAINT crew_unique UNIQUE (sheet_id, name)
);

-- A crew's members: a person is in a crew at most once (and never as well as being its lead).
CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    crew_id   BIGINT NOT NULL REFERENCES crew (id),
    person_id BIGINT NOT NULL REFERENCES person (id),
    CONSTRAINT crew_member_unique UNIQUE (crew_id, person_id)
);
