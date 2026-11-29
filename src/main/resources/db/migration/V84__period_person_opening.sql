-- Opening balances pasted for a period: each person's amount (the sum of every line pasted for them) added to the
-- figure carried into the period. A person with no row has an opening of 0.00.
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    opening   NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
