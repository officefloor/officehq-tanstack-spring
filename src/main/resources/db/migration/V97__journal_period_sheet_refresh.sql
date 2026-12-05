-- The journal triggers read their table's columns when they are created: create the period's and the
-- sheet's again so they know the columns added since (period.locked, sheet.cloned_from). Without this a
-- period is not journalled, and a sheet put back as of a date loses its periods.
DROP TRIGGER journal_period;
CREATE TRIGGER journal_period AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
DROP TRIGGER journal_sheet;
CREATE TRIGGER journal_sheet AFTER INSERT, UPDATE, DELETE ON sheet FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
