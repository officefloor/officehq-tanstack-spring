-- A pool membership may carry a from-date and a to-date (both optional, inclusive); a to-date is
-- never before the from-date. A journal trigger reads its table's columns when it is created (see
-- V68): create it again.
ALTER TABLE pool_member ADD COLUMN from_date DATE;
ALTER TABLE pool_member ADD COLUMN to_date DATE;
ALTER TABLE pool_member ADD CONSTRAINT pool_member_to_after_from
    CHECK (to_date IS NULL OR from_date IS NULL OR to_date >= from_date);
DROP TRIGGER journal_pool_member;
CREATE TRIGGER journal_pool_member AFTER INSERT, UPDATE, DELETE ON pool_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
