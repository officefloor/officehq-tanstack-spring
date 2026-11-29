package net.officefloor.hq.app.periods;

import net.officefloor.hq.app.audit.SheetChange;

/** A period added to a sheet (its name, from and to date), closed (its name and fixed due-total), or reopened (its name). */
public record PeriodChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PeriodChanged added(String user, Period p) {
        return new PeriodChanged("PERIOD_ADDED", p.getSheetId(), user,
                "period=" + p.getName() + " from=" + p.getFrom() + " to=" + p.getTo()
                        + (p.getCap() == null ? "" : " cap=" + p.getCap()));
    }

    /** A period closed; {@code auto}: closed by a change of the sheet's today past its grace days (auto=yes). */
    static PeriodChanged closed(String user, Period p, boolean auto) {
        return new PeriodChanged("PERIOD_CLOSED", p.getSheetId(), user,
                "period=" + p.getName() + " total=" + p.getClosedTotal().toPlainString() + (auto ? " auto=yes" : ""));
    }

    /** A period soft-closed: its name and the due-total fixed then. */
    static PeriodChanged softClosed(String user, Period p) {
        return new PeriodChanged("PERIOD_SOFT_CLOSED", p.getSheetId(), user,
                "period=" + p.getName() + " total=" + p.getClosedTotal().toPlainString());
    }

    static PeriodChanged locked(String user, Period p) {
        return new PeriodChanged("PERIOD_LOCKED", p.getSheetId(), user, "period=" + p.getName());
    }

    static PeriodChanged unlocked(String user, Period p) {
        return new PeriodChanged("PERIOD_UNLOCKED", p.getSheetId(), user, "period=" + p.getName());
    }

    static PeriodChanged reopened(String user, Period p) {
        return new PeriodChanged("PERIOD_REOPENED", p.getSheetId(), user, "period=" + p.getName());
    }

    /** An opening balance pasted: the person's name, the period's and the amount added. */
    static PeriodChanged openingSet(String user, Period p, String name, java.math.BigDecimal amount) {
        return new PeriodChanged("OPENING_SET", p.getSheetId(), user,
                "name=" + name + " period=" + p.getName() + " amount=" + amount.setScale(2).toPlainString());
    }

    /** A fiscal year rolled over: the old year (FY<yyyy>) and how many periods of the next were made. */
    static PeriodChanged rolledOver(String user, String sheetId, String fy, int made) {
        return new PeriodChanged("ROLLOVER", sheetId, user, "fy=" + fy + " periods=" + made);
    }

    /** A rollover undone: the old year (FY<yyyy>) it rolled over. */
    static PeriodChanged rolloverUndone(String user, String sheetId, String fy) {
        return new PeriodChanged("ROLLOVER_UNDONE", sheetId, user, "fy=" + fy);
    }
}
