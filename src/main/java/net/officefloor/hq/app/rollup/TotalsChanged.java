package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** The sheet's totals after a change moved them: TOTALS claimed-total=… due-total=… overdue-total=… */
record TotalsChanged(String sheetId, String user, String claimedTotal, String dueTotal, String overdueTotal) implements SheetChange {

    @Override
    public String event() {
        return "TOTALS";
    }

    @Override
    public String fields() {
        return "claimed-total=" + claimedTotal + " due-total=" + dueTotal + " overdue-total=" + overdueTotal;
    }

    /** Only reports figures: never carries the {@code for=} of a delegation. */
    @Override
    public boolean reportsFigures() {
        return true;
    }
}
