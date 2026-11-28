package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.audit.SheetChange;

/** A steward archived the sheet. */
public record SheetArchived(String sheetId, String user) implements SheetChange {

    @Override
    public String event() { return "SHEET_ARCHIVED"; }

    @Override
    public String fields() { return ""; }

    @Override
    public String line() { return event() + " sheet=" + sheetId + " by=" + user; }
}
