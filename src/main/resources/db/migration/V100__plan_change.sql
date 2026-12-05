-- A plan's amount changes, oldest first: the sheet's today when the amount was changed and the new
-- amount. The plan's own amount is always its latest; claims already generated keep theirs, the
-- claims generated from then on take the new one.
CREATE TABLE plan_change (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id     BIGINT         NOT NULL REFERENCES plan (id) ON DELETE CASCADE,
    changed_on  DATE           NOT NULL,
    amount      DECIMAL(15, 2) NOT NULL,
    CONSTRAINT plan_change_amount_not_negative CHECK (amount >= 0)
);
