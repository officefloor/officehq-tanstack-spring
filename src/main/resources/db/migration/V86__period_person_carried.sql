-- Closing or soft-closing a period fixes, besides every person's due-total for it, every person's
-- carried figure for it at that moment. A person with no row (added after the close) shows 0.00.
-- Reopening the period removes its rows: the figures are live again.
CREATE TABLE period_person_carried (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    carried   DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
