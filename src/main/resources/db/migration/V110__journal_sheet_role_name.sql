-- Rebuilding sheet_role (V101) left its journal trigger bound to the temporary copy table's name,
-- so its changes were journalled under that name and no as-of view put the roles back. The trigger
-- is created again so it journals under SHEET_ROLE; lines already written under the copy's name
-- are given the table's own.
DROP TRIGGER journal_sheet_role;
CREATE TRIGGER journal_sheet_role AFTER INSERT, UPDATE, DELETE ON sheet_role FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.ChangeJournalTrigger';
UPDATE change_journal SET table_name = 'SHEET_ROLE' WHERE table_name LIKE 'SHEET\_ROLE\_COPY\_%';
