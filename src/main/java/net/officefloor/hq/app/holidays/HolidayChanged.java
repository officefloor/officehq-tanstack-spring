package net.officefloor.hq.app.holidays;

import net.officefloor.hq.app.audit.SheetChange;

/** A holiday added to a sheet: its date. */
public record HolidayChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static HolidayChanged added(String user, Holiday h) {
        return new HolidayChanged("HOLIDAY_ADDED", h.getSheetId(), user, "date=" + h.getDate());
    }
}
