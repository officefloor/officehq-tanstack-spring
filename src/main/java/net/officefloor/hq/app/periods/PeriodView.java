package net.officefloor.hq.app.periods;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.sheet.SheetSettings;

/**
 * A period as the screen sees it; dates as yyyy-MM-dd. A closed period carries the due-total fixed
 * when it was closed (two decimals) and each person's due-total for it fixed then, by person id (a
 * person not in it shows 0.00) and each person's carried figure for it fixed then ({@code personCarried},
 * likewise); so does a soft-closed one (soft true, closed false); an open one
 * null for both. {@code cap} is the most OPEN or PENDING claims a person may have in it (null: none). {@code fy} is the fiscal year its from-date falls in (FY&lt;yyyy&gt;, by the calendar
 * year of the fiscal year's first day, the sheet's fiscal start month). {@code personOpening} is each
 * person's opening balance for it, the sum of the pasted lines, by person id (a person with none is left
 * out), open or closed: while open it is added to their live carried figure. {@code locked}: a steward
 * has locked it, so it cannot be reopened. {@code claimsCount}: how many of the sheet's claims belong to
 * it, by their due-by falling inside it, VOID and DELETED claims left out.
 */
public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal,
        Map<String, String> personTotals, boolean soft, String fy, Integer cap, Map<String, String> personCarried,
        Map<String, String> personOpening, boolean locked, int claimsCount) {

    static PeriodView of(Period period, List<PeriodPersonTotal> fixed, int fiscalStartMonth,
            List<OpeningBalance> openings, List<Claim> claims) {
        int claimsCount = (int) claims.stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .filter(c -> c.getDueBy() != null && period.contains(c.getDueBy()))
                .count();
        Map<String, java.math.BigDecimal> opening = new LinkedHashMap<>();
        for (OpeningBalance o : openings) {
            if (o.getPeriodId().equals(period.getId())) {
                opening.merge(o.getPersonId().toString(), o.getAmount(), java.math.BigDecimal::add);
            }
        }
        Map<String, String> personOpening = new LinkedHashMap<>();
        opening.forEach((k, v) -> personOpening.put(k, v.toPlainString()));
        Map<String, String> personTotals = null;
        Map<String, String> personCarried = null;
        if (period.isFixed()) {
            personTotals = new LinkedHashMap<>();
            personCarried = new LinkedHashMap<>();
            for (PeriodPersonTotal t : fixed) {
                if (t.getPeriodId().equals(period.getId())) {
                    personTotals.put(t.getPersonId().toString(), t.getTotal().toPlainString());
                    if (t.getCarried() != null) {
                        personCarried.put(t.getPersonId().toString(), t.getCarried().toPlainString());
                    }
                }
            }
        }
        return new PeriodView(period.getId(), period.getName(), period.getFrom().toString(),
                period.getTo().toString(), period.isClosed(),
                period.getClosedTotal() == null ? null : period.getClosedTotal().toPlainString(), personTotals,
                period.isSoftClosed(),
                "FY" + SheetSettings.fiscalYearOf(period.getFrom(), fiscalStartMonth),
                period.getCap(), personCarried, personOpening, period.isLocked(), claimsCount);
    }
}
