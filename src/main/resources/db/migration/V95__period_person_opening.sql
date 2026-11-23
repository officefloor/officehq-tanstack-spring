-- Each person's opening balance for a period: pasted amounts, added together, counted in their
-- carried figure for the period (live while it is open; fixed into the carried figure at closing).
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    opening   DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
