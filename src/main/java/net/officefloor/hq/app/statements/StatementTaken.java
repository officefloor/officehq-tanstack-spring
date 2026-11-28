package net.officefloor.hq.app.statements;

import net.officefloor.hq.app.audit.SheetChange;

/** A statement taken for a person: their name, their due-total then (two decimals, or n/a) and how many claims counted, then
 *  the date it was taken as of (when one was given). */
public record StatementTaken(String sheetId, String user, String name, String dueTotal, int claims,
                             java.time.LocalDate asOf) implements SheetChange {

    @Override
    public String event() {
        return "STATEMENT";
    }

    @Override
    public String fields() {
        return "name=" + name + " due-total=" + dueTotal + " claims=" + claims + (asOf == null ? "" : " asof=" + asOf);
    }
}
