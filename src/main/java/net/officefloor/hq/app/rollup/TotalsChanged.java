package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** The sheet's totals after a change moved them: TOTALS claimed-total=… due-total=… */
record TotalsChanged(String sheetId, String user, String claimedTotal, String dueTotal) implements SheetChange {

    @Override
    public String event() {
        return "TOTALS";
    }

    @Override
    public String fields() {
        return "claimed-total=" + claimedTotal + " due-total=" + dueTotal;
    }
}
