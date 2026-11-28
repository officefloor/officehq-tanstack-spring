package net.officefloor.hq.app.periods;

import net.officefloor.hq.app.audit.SheetChange;

/** A period added to a sheet (its name, from and to date), closed (its name and fixed due-total), or reopened (its name). */
public record PeriodChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PeriodChanged added(String user, Period p) {
        return new PeriodChanged("PERIOD_ADDED", p.getSheetId(), user,
                "period=" + p.getName() + " from=" + p.getFrom() + " to=" + p.getTo());
    }

    static PeriodChanged closed(String user, Period p) {
        return new PeriodChanged("PERIOD_CLOSED", p.getSheetId(), user,
                "period=" + p.getName() + " total=" + p.getClosedTotal().toPlainString());
    }

    static PeriodChanged reopened(String user, Period p) {
        return new PeriodChanged("PERIOD_REOPENED", p.getSheetId(), user, "period=" + p.getName());
    }
}
