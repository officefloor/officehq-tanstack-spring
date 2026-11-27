-- Closing (or soft-closing) a period fixes every pool member's cut as it stood at that moment: one row
-- per member of a pool (a stored pool, or a crew's pool by its negative id), the member a person
-- (person_id) or a pool (member_pool, its name); cut is null when the member had no cut then.
-- Reopening the period deletes its rows, so its cuts are live again.
CREATE TABLE period_pool_cut (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    period_id   BIGINT         NOT NULL REFERENCES period (id),
    pool_id     BIGINT         NOT NULL,
    person_id   BIGINT,
    member_pool VARCHAR(200),
    cut         DECIMAL(14, 2)
);
