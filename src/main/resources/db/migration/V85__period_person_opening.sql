-- Opening balances pasted for a period: each person's amount added to their carried figure for it.
-- Pasted amounts for the same person and period add up. A closed period keeps the carried figure fixed
-- when it closed; reopened, its carried figure (live again) includes every opening amount.
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    amount    DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
