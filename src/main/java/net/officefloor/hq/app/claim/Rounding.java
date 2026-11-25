package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * How a claim's live figures round: a claim dated before the sheet's policy date (none: its today)
 * rounds half up; one dated on or after it rounds half to even. A correction rounds by the date of
 * the claim it corrects. A rounding mode in force on that date (the sheet's dated rounding setting,
 * half-up or half-even) takes the policy date's place.
 */
public final class Rounding {

    private Rounding() {}

    /** The rounding for figures of a claim whose rounding date is {@code date}. */
    public static RoundingMode modeFor(Sheet sheet, LocalDate date) {
        String mode = sheet == null || date == null ? null : sheet.roundingOn(date);
        if ("half-up".equals(mode)) return RoundingMode.HALF_UP;
        if ("half-even".equals(mode)) return RoundingMode.HALF_EVEN;
        LocalDate policy = sheet == null ? null : sheet.policyDateInForce();
        return policy != null && date != null && date.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /** The amount times a percent rate, rounded to two decimals as {@code mode} says. */
    public static BigDecimal due(BigDecimal amount, BigDecimal pct, RoundingMode mode) {
        return amount.multiply(pct).movePointLeft(2).setScale(2, mode);
    }

    /** The date a claim's rounding follows: its own, or for a correction the corrected claim's. */
    public static LocalDate dateOf(Claim claim, ClaimRepository claims) {
        if (claim.isCorrection() && claim.getCorrects() != null) {
            return claims.findBySheetIdAndPersonIdOrderByIdAsc(claim.getSheetId(), claim.getPersonId()).stream()
                    .filter(c -> claim.getCorrects().equals(c.getNumber()))
                    .map(Claim::getDate)
                    .findFirst()
                    .orElse(claim.getDate());
        }
        return claim.getDate();
    }
}
