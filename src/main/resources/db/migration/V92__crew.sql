-- The sheet's crews: a name (trimmed, once per sheet) and a lead (a person of the sheet), and
-- their members: people of the sheet, each at most once per crew (never the crew's lead).
CREATE TABLE crew (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL,
    name VARCHAR(200) NOT NULL,
    lead_person_id BIGINT NOT NULL,
    CONSTRAINT crew_unique UNIQUE (sheet_id, name)
);

CREATE TABLE crew_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    crew_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    CONSTRAINT crew_member_crew FOREIGN KEY (crew_id) REFERENCES crew (id),
    CONSTRAINT crew_member_unique UNIQUE (crew_id, person_id)
);
