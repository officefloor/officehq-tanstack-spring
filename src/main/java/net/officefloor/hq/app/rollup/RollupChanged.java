package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** A person's figures after a change moved them: ROLLUP person=… claimed=… due-total=… overdue-total=… */
record RollupChanged(String sheetId, String user, String person, String claimed, String dueTotal, String overdueTotal) implements SheetChange {

    @Override
    public String event() {
        return "ROLLUP";
    }

    @Override
    public String fields() {
        return "person=" + person + " claimed=" + claimed + " due-total=" + dueTotal + " overdue-total=" + overdueTotal;
    }

    /** Only reports figures: never carries the {@code for=} of a delegation. */
    @Override
    public boolean reportsFigures() {
        return true;
    }
}
