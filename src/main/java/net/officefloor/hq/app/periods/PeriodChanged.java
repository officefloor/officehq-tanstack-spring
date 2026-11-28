package net.officefloor.hq.app.periods;

import net.officefloor.hq.app.audit.SheetChange;

/** A period added to a sheet: its name, from and to date. */
public record PeriodChanged(String event, String sheetId, String user, String name, String from, String to)
        implements SheetChange {

    static PeriodChanged added(String user, Period p) {
        return new PeriodChanged("PERIOD_ADDED", p.getSheetId(), user, p.getName(), p.getFrom().toString(), p.getTo().toString());
    }

    @Override
    public String fields() {
        return "period=" + name + " from=" + from + " to=" + to;
    }
}
