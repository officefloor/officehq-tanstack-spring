-- A person's opening balance for a period: pasted amounts added up, counted into their carried figure
-- for that period (while it is open; closing fixes the carried figure with it included).
CREATE TABLE period_opening (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(200)   NOT NULL,
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    amount    DECIMAL(14, 2) NOT NULL,
    CONSTRAINT period_opening_unique UNIQUE (period_id, person_id)
);
CREATE INDEX period_opening_sheet ON period_opening (sheet_id);
