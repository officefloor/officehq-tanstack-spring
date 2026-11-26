-- A sheet's crews: a trimmed name (at most once per sheet) and a lead, a person of the sheet; and its
-- members: each a person of the sheet at most once per crew, never the crew's lead.
CREATE TABLE crew (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    name     VARCHAR(200) NOT NULL,
    lead_id  BIGINT       NOT NULL REFERENCES person (id),
    CONSTRAINT crew_unique UNIQUE (sheet_id, name)
);

CREATE TABLE crew_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    crew_id   BIGINT NOT NULL REFERENCES crew (id),
    person_id BIGINT NOT NULL REFERENCES person (id),
    CONSTRAINT crew_member_unique UNIQUE (crew_id, person_id)
);
