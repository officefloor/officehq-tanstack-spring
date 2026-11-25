package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * The late charge on an overdue claim (OPEN or PENDING, its due-by, fixed when it was created, before
 * the sheet's today): for each full 30 days it is overdue, the late percent in force on that boundary date (the due-by
 * plus 30, 60, 90 ... days) of the claim's figure, rounded to two decimals like a due (see {@link Rounding}), the
 * charges added up; a boundary whose percent is 0.00 adds nothing. It is never bound by a statement (it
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
        java.math.RoundingMode mode = Rounding.modeFor(sheet, claim.getDate());
        BigDecimal total = zero;
        for (long n = 1; n <= periods; n++) {
            BigDecimal pct = sheet.latePctOn(dueBy.plusDays(30 * n));
            if (pct.signum() != 0) {
                total = total.add(Rounding.due(figure, pct, mode));
            }
        }
        return total;
    }

    /**
     * The claim's due: the figure with its late charge on top, then raised to the floor in force on
     * the claim's date (the floor is applied last). A settled figure is frozen as it is, and a
     * correction has no floor (nor charge). None stays none.
     */
    public static BigDecimal withCharge(Claim claim, BigDecimal figure, Sheet sheet) {
        if (figure == null) {
            return null;
        }
        if (claim.getSettledDue() != null) {
            return figure;
        }
        return floored(claim, figure.add(of(claim, figure, sheet)), sheet);
    }

    /** The due were the claim OPEN: the figure with the charge it would carry on top, then floored; none stays none. */
    public static BigDecimal withChargeAsOpen(Claim claim, BigDecimal figure, Sheet sheet) {
        return figure == null ? null : floored(claim, figure.add(ofAsOpen(claim, figure, sheet)), sheet);
    }

    /** The greater of a due and the floor in force on the claim's date; a correction has no floor. */
    private static BigDecimal floored(Claim claim, BigDecimal due, Sheet sheet) {
        if (sheet == null || claim.isCorrection()) {
            return due;
        }
        return due.max(sheet.floorOn(claim.getDate()));
    }
}
