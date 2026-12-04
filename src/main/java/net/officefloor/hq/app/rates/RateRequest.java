package net.officefloor.hq.app.rates;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The rate form: a grade (A, B or C), a percent (0.00 or more, up to two decimals) and a from-date
 * (yyyy-MM-dd; blank for a rate that applies from the beginning of time) and a to-date (yyyy-MM-dd;
 * blank for none).
 */
public record RateRequest(
        @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
        @NotNull @Pattern(regexp = "\\s*(\\d{1,5}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String rate,
        String from,
        String to) {
}
