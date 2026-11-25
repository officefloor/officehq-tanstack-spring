package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * The late charge on an overdue claim (OPEN or PENDING, its due-by, fixed when it was created, before
 * the sheet's today): the late percent in force on the claim's date, of the claim's figure, for every full 30 days it is
 * overdue, rounded to two decimals like a due (see {@link Rounding}). It is never bound by a statement (it
 * keeps following the sheet's today); settling freezes it into the settled figure. A correction
 * (a negative amount) never carries one, nor does a claim while it is deferred.
 */
public final class LateCharge {

    private LateCharge() {}

    /** The charge on {@code claim} whose figure is {@code figure} (none: no charge). */
    public static BigDecimal of(Claim claim, BigDecimal figure, Sheet sheet) {
        if (!claim.getStatus().isOpen() || (sheet != null && claim.isDeferredOn(sheet.getToday()))) {
            return BigDecimal.ZERO.setScale(2);
        }
        return ofAsOpen(claim, figure, sheet);
    }

    /** The charge {@code claim} would carry today were it OPEN, whatever its status. */
    public static BigDecimal ofAsOpen(Claim claim, BigDecimal figure, Sheet sheet) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (figure == null || sheet == null || claim.isCorrection() || sheet.getToday() == null) {
            return zero;
        }
        LocalDate dueBy = claim.getDueBy();
        long days = ChronoUnit.DAYS.between(dueBy, sheet.getToday());
        long periods = days > 0 ? days / 30 : 0;
        if (periods == 0) {
            return zero;
        }
        return figure.multiply(sheet.latePctOn(claim.getDate())).multiply(BigDecimal.valueOf(periods))
                .movePointLeft(2).setScale(2, Rounding.modeFor(sheet, claim.getDate()));
    }

    /** The figure with its late charge on top; none stays none. */
    public static BigDecimal withCharge(Claim claim, BigDecimal figure, Sheet sheet) {
        return figure == null ? null : figure.add(of(claim, figure, sheet));
    }

    /** The figure with the charge it would carry were it OPEN on top; none stays none. */
    public static BigDecimal withChargeAsOpen(Claim claim, BigDecimal figure, Sheet sheet) {
        return figure == null ? null : figure.add(ofAsOpen(claim, figure, sheet));
    }
}
