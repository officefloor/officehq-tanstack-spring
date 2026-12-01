package net.officefloor.hq.app.periods;

/** A period as the screen sees it; dates as yyyy-MM-dd. */
public record PeriodView(long id, String name, String from, String to) {

    static PeriodView of(Period period) {
        return new PeriodView(period.getId(), period.getName(), period.getFrom().toString(),
                period.getTo().toString());
    }
}
