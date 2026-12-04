-- The as-of view shows every cell on the screen as it stood at the end of a date, so the change
-- journal (V47) also records the remaining rows a sheet shows: statements, claim logs, patrons,
-- watches, roles, delegations and retired claim numbers.
CREATE TRIGGER journal_statement AFTER INSERT, UPDATE, DELETE ON statement FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_claim_log AFTER INSERT, UPDATE, DELETE ON claim_log FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_person_patron AFTER INSERT, UPDATE, DELETE ON person_patron FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_person_watch AFTER INSERT, UPDATE, DELETE ON person_watch FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_sheet_role AFTER INSERT, UPDATE, DELETE ON sheet_role FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_delegation AFTER INSERT, UPDATE, DELETE ON delegation FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
CREATE TRIGGER journal_claim_number_retired AFTER INSERT, UPDATE, DELETE ON claim_number_retired FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
