-- Each person's opening balance for a period: pasted amounts added to their carried figure for it.
-- Kept through a close and a reopen (a close fixes the carried figure, opening included).
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    amount    DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
