package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A draft claim's amount changed in its row: the claim form's amount, under the same rule. */
public record AmountRequest(
        @NotNull @Pattern(regexp = "\\s*-?(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount) {
}
