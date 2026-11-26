package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * The late charge on an overdue claim (OPEN or PENDING, its due-by, fixed when it was created,
 * plus its grade's grace, before the sheet's today): for each full 30 days it is overdue, the late percent in force on that boundary date (the due-by
 * plus the grace, plus 30, 60, 90 ... days) of the claim's floored figure plus the charges of the boundaries before it (compounding), rounded to two decimals like a due (see {@link Rounding}), the
 * charges added up; a boundary whose percent is 0.00 adds nothing. A statement binds it with the
 * claim's figure (the bound figure is the due shown then, charge included); settling freezes it into the settled figure. A correction
 * (a negative amount) never carries one, nor does a claim while it is deferred, nor one whose charge a steward waived.
 */
public final class LateCharge {

    private LateCharge() {}

    /**
     * The date a claim's lateness is counted from: its due-by plus the grace days, in force on the
     * claim's date, of {@code grade} (its person's grade on the claim's date); its due-by when none.
     */
    public static LocalDate graceDueBy(Claim claim, Sheet sheet, String grade) {
        LocalDate dueBy = claim.getDueBy();
        if (dueBy == null || sheet == null) return dueBy;
        Integer grace = sheet.gradeGraceOn(grade, claim.getDate());
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }

    /** Whether a claim is overdue: OPEN or PENDING and not deferred, its due-by plus its grade's grace before the sheet's today. */
    public static boolean isOverdue(Claim claim, Sheet sheet, String grade, LocalDate today) {
        LocalDate from = graceDueBy(claim, sheet, grade);
        return today != null && claim.getStatus().isOpen() && !claim.isDeferredOn(today) && from != null && from.isBefore(today);
    }

    /** The charge on {@code claim} whose figure is {@code figure} (none: no charge). */
    public static BigDecimal of(Claim claim, BigDecimal figure, Sheet sheet, String grade) {
        if (!claim.getStatus().isOpen() || (sheet != null && claim.isDeferredOn(sheet.getToday()))) {
            return BigDecimal.ZERO.setScale(2);
        }
        return ofAsOpen(claim, figure, sheet, grade);
    }

    /** The charge {@code claim} would carry today were it OPEN, whatever its status. */
    public static BigDecimal ofAsOpen(Claim claim, BigDecimal figure, Sheet sheet, String grade) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (figure == null || sheet == null || claim.isCorrection() || claim.isWaived() || sheet.getToday() == null) {
            return zero;
        }
        LocalDate dueBy = graceDueBy(claim, sheet, grade);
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
                total = total.add(Rounding.due(figure.add(total), pct, mode));
            }
        }
        return total;
    }

    /**
     * The claim's due: the figure raised to the floor in force on the claim's date, with the late
     * charge worked out on that floored figure on top (the floor is applied before the charge). A settled figure is frozen as it is, and a
     * correction has no floor (nor charge). None stays none.
     */
    public static BigDecimal withCharge(Claim claim, BigDecimal figure, Sheet sheet, String grade) {
        if (figure == null) {
            return null;
        }
        if (claim.getSettledDue() != null || claim.isBound()) {
            // A settled figure is frozen; a bound one is the due shown when the statement was taken,
            // late charge and floor included.
            return figure;
        }
        BigDecimal floored = floored(claim, figure, sheet);
        return floored.add(of(claim, floored, sheet, grade));
    }

    /** The due were the claim OPEN: the floored figure with the charge it would carry on it on top; none stays none. */
    public static BigDecimal withChargeAsOpen(Claim claim, BigDecimal figure, Sheet sheet, String grade) {
        if (figure == null) {
            return null;
        }
        BigDecimal floored = floored(claim, figure, sheet);
        return floored.add(ofAsOpen(claim, floored, sheet, grade));
    }

    /** The greater of a figure and the floor in force on the claim's date; a correction has no floor. */
    public static BigDecimal floored(Claim claim, BigDecimal figure, Sheet sheet) {
        if (sheet == null || claim.isCorrection()) {
            return figure;
        }
        return figure.max(sheet.floorOn(claim.getDate()));
    }
}
