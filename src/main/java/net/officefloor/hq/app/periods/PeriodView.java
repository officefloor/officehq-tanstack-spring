package net.officefloor.hq.app.periods;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A period as the screen sees it; dates as yyyy-MM-dd. A closed period carries the due-total fixed
 * when it was closed (two decimals) and each person's due-total for it fixed then, by person id (a
 * person not in it shows 0.00); so does a soft-closed one (soft true, closed false); an open one
 * null for both.
 */
public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal,
        Map<String, String> personTotals, boolean soft) {

    static PeriodView of(Period period, List<PeriodPersonTotal> fixed) {
        Map<String, String> personTotals = null;
        if (period.isFixed()) {
            personTotals = new LinkedHashMap<>();
            for (PeriodPersonTotal t : fixed) {
                if (t.getPeriodId().equals(period.getId())) {
                    personTotals.put(t.getPersonId().toString(), t.getTotal().toPlainString());
                }
            }
        }
        return new PeriodView(period.getId(), period.getName(), period.getFrom().toString(),
                period.getTo().toString(), period.isClosed(),
                period.getClosedTotal() == null ? null : period.getClosedTotal().toPlainString(), personTotals,
                period.isSoftClosed());
    }
}
