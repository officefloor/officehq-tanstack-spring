-- Crews and their members are journalled like pools, so a sheet seen as of a date shows its crews
-- as they stood then.
CREATE TRIGGER journal_crew AFTER INSERT, UPDATE, DELETE ON crew FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_crew_member AFTER INSERT, UPDATE, DELETE ON crew_member FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
