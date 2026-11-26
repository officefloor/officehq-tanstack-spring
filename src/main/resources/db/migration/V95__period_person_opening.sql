-- Opening balances: an amount per person per period, added to what is carried into the period.
-- Each pasted line adds its amount to the person's opening for that period. While the period is
-- open its carried figure is the live figure plus the opening; closing fixes the sum.
CREATE TABLE period_person_opening (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL,
    opening   DECIMAL(16, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
