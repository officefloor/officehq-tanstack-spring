-- Closing a period fixes, besides its own due-total, each person's due-total for it (the due of
-- their counting claims dated in it) at that moment, for every person then on the sheet. A person
-- with no row here shows 0.00 for the closed period. Reopening the period deletes its rows.
CREATE TABLE period_person_total (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    period_id BIGINT         NOT NULL REFERENCES period (id),
    person_id BIGINT         NOT NULL REFERENCES person (id),
    total     DECIMAL(14, 2) NOT NULL,
    CONSTRAINT period_person_total_unique UNIQUE (period_id, person_id)
);
