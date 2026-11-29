package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.audit.SheetChange;

/** A sheet was made as a clone of another: the clone's first line, SHEET_CLONED from=&lt;the sheet cloned&gt;. */
public record SheetCloned(String sheetId, String user, String from) implements SheetChange {

    @Override
    public String event() { return "SHEET_CLONED"; }

    @Override
    public String fields() { return "from=" + from; }
}
