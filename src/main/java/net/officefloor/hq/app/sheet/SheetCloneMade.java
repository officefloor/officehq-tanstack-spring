package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.audit.SheetChange;

/** A steward cloned the sheet to another id: SHEET_CLONE_MADE to=&lt;the clone's id&gt;, on the sheet cloned. */
public record SheetCloneMade(String sheetId, String user, String to) implements SheetChange {

    @Override
    public String event() { return "SHEET_CLONE_MADE"; }

    @Override
    public String fields() { return "to=" + to; }
}
