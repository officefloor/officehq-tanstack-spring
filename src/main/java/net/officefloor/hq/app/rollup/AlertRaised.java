package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** A person's due-total crossed above the sheet's alert threshold: ALERT name=… due-total=… */
record AlertRaised(String sheetId, String user, String name, String dueTotal) implements SheetChange {

    @Override
    public String event() {
        return "ALERT";
    }

    @Override
    public String fields() {
        return "name=" + name + " due-total=" + dueTotal;
    }

    /** Only reports figures: never carries the {@code for=} of a delegation. */
    @Override
    public boolean reportsFigures() {
        return true;
    }
}
