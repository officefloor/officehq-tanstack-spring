-- A plan's amount changes: on the sheet's today the plan's amount became this one. Claims generated
-- from then on take the new amount; claims already generated keep theirs.
CREATE TABLE plan_change (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    plan_id    BIGINT NOT NULL REFERENCES plan (id),
    changed_on DATE NOT NULL,
    amount     DECIMAL(19, 2) NOT NULL
);
