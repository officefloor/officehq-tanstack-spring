package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * The late charge on an overdue claim (OPEN, its due-by, its date plus the sheet's terms, before
 * the sheet's today): the sheet's late percent of the claim's figure for every full 30 days it is
 * overdue, rounded half to even to two decimals like a due. It is never bound by a statement (it
 * keeps following the sheet's today); settling freezes it into the settled figure. A correction
 * (a negative amount) never carries one.
 */
public final class LateCharge {

    private LateCharge() {}

    /** The charge on {@code claim} whose figure is {@code figure} (none: no charge). */
    public static BigDecimal of(Claim claim, BigDecimal figure, Sheet sheet) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (figure == null || sheet == null || claim.getStatus() != ClaimStatus.OPEN || claim.isCorrection() || sheet.getToday() == null) {
            return zero;
        }
        LocalDate dueBy = claim.getDate().plusDays(sheet.getTerms());
        long days = ChronoUnit.DAYS.between(dueBy, sheet.getToday());
        long periods = days > 0 ? days / 30 : 0;
        if (periods == 0) {
            return zero;
        }
        return figure.multiply(sheet.getLatePct()).multiply(BigDecimal.valueOf(periods))
                .movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN);
    }

    /** The figure with its late charge on top; none stays none. */
    public static BigDecimal withCharge(Claim claim, BigDecimal figure, Sheet sheet) {
        return figure == null ? null : figure.add(of(claim, figure, sheet));
    }
}
