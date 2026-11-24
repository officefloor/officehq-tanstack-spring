-- Closing a period fixes, besides its due-total, every person's due-total for it at that moment:
-- the due of the person's counted claims dated in the period. A person with no row (added after
-- the close) shows 0.00 for it. Reopening the period removes its rows: the figures are live again.
CREATE TABLE period_person_total (
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    total     DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (period_id, person_id)
);
