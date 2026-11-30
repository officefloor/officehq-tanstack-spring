-- An as-of view shows every table kept under a sheet as it stood at the end of a date, so every one of
-- them now writes its history too (see V48): statements, periods (and their per-person totals and
-- claim numbering), the claim log, patrons, watches, roles, permissions and delegations.
CREATE TRIGGER statement_history AFTER INSERT, UPDATE, DELETE ON statement FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER period_history AFTER INSERT, UPDATE, DELETE ON period FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER period_person_total_history AFTER INSERT, UPDATE, DELETE ON period_person_total FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER claim_sequence_history AFTER INSERT, UPDATE, DELETE ON claim_sequence FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER claim_log_history AFTER INSERT, UPDATE, DELETE ON claim_log FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER person_patron_history AFTER INSERT, UPDATE, DELETE ON person_patron FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER person_watch_history AFTER INSERT, UPDATE, DELETE ON person_watch FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER sheet_role_history AFTER INSERT, UPDATE, DELETE ON sheet_role FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER sheet_permission_history AFTER INSERT, UPDATE, DELETE ON sheet_permission FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
CREATE TRIGGER steward_delegation_history AFTER INSERT, UPDATE, DELETE ON steward_delegation FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
