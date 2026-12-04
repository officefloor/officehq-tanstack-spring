package net.officefloor.hq.app.claims;

import java.util.List;

/**
 * A sheet's rollup totals, each with two decimals: claimed-total, due-total and overdue-total;
 * and every person's due-total (n/a ones left out) and overdue-total, in list order, from which a
 * tree's consolidated totals are trimmed once over all its people; and every person's
 * settled-total, open-total and cut total, in list order, trimmed the same way.
 */
public record SheetTotals(String claimedTotal, String dueTotal, String overdueTotal, List<String> dueFigures,
        List<String> overdueFigures, List<String> settledFigures, List<String> openFigures,
        List<String> cutFigures) {
}
