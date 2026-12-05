-- Closing (or soft-closing) a period also fixes every pool member's cut for it as it stood at that
-- moment, one row per member with a cut then (keyed by its pool or crew and the person or pool it is).
-- Reopening removes the rows, so the cut is live again.
CREATE TABLE period_pool_cut (
    period_id  BIGINT         NOT NULL REFERENCES period (id),
    member_key VARCHAR(100)   NOT NULL,
    cut        DECIMAL(15, 2) NOT NULL,
    PRIMARY KEY (period_id, member_key)
);

CREATE TRIGGER journal_period_pool_cut AFTER INSERT, UPDATE, DELETE ON period_pool_cut FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
