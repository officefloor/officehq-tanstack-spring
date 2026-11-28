package net.officefloor.hq.app.statements;

import net.officefloor.hq.app.audit.SheetChange;

/** A person's last statement cancelled by a steward: their name and the cancelled statement's due-total (two
 *  decimals, or n/a). */
public record StatementCancelled(String sheetId, String user, String name, String dueTotal) implements SheetChange {

    @Override
    public String event() {
        return "STATEMENT_CANCELLED";
    }

    @Override
    public String fields() {
        return "name=" + name + " due-total=" + dueTotal;
    }
}
