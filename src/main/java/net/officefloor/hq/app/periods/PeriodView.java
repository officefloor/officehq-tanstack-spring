package net.officefloor.hq.app.periods;

/**
 * A period as the screen sees it; dates as yyyy-MM-dd. A closed period carries the due-total fixed
 * when it was closed (two decimals); an open one null.
 */
public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal) {

    static PeriodView of(Period period) {
        return new PeriodView(period.getId(), period.getName(), period.getFrom().toString(),
                period.getTo().toString(), period.isClosed(),
                period.getClosedTotal() == null ? null : period.getClosedTotal().toPlainString());
    }
}
