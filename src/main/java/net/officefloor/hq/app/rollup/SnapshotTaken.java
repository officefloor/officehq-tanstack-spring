package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** A person's due-total as it stood on the day the sheet's today is leaving: SNAPSHOT name=… due-total=… */
record SnapshotTaken(String sheetId, String user, String name, String dueTotal) implements SheetChange {

    @Override
    public String event() {
        return "SNAPSHOT";
    }

    @Override
    public String fields() {
        return "name=" + name + " due-total=" + dueTotal;
    }

    /** Written while the today being left is still the sheet's today, as part of the user's change of it: it carries
     *  the {@code for=} of a delegation covering that day, like the change itself. */
    @Override
    public boolean reportsFigures() {
        return false;
    }
}
