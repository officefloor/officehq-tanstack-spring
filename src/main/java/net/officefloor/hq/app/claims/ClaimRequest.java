package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The claim form: an amount (required; a number with up to two decimals, 0.00 or more), a date
 * (yyyy-MM-dd; blank takes the sheet's today) and a note (may be empty).
 */
public record ClaimRequest(
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount,
        String date,
        @Size(max = 1000) String note) {
}
