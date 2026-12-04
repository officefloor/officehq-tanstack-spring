package net.officefloor.hq.app.plans;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The plan form: an amount as the claim form takes one for a new claim that corrects nothing (a
 * number with up to two decimals, 0.00 or more), a start date and an end date (yyyy-MM-dd; the end
 * not before the start) and either every N days (a whole number, at least 1) or a day of the month
 * (a whole number, 1 to 31) — exactly one of the two; a blank one counts as left out — and
 * optionally one of the sheet's descendants to make the claims on (blank: the sheet itself).
 */
public record PlanRequest(
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount,
        @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String start,
        @Pattern(regexp = "\\s*(0*[1-9]\\d{0,5})?\\s*") String every,
        @Pattern(regexp = "\\s*(0*([1-9]|[12]\\d|3[01]))?\\s*") String day,
        @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String end,
        String sheet) {
}
