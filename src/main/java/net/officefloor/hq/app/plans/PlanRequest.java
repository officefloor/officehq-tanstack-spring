package net.officefloor.hq.app.plans;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The plan form: an amount as the claim form takes one for a new claim that corrects nothing (a
 * number with up to two decimals, 0.00 or more), a start date and an end date (yyyy-MM-dd; the end
 * not before the start) and every N days (a whole number, at least 1).
 */
public record PlanRequest(
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount,
        @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String start,
        @NotNull @Pattern(regexp = "\\s*0*[1-9]\\d{0,5}\\s*") String every,
        @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String end) {
}
