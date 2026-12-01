package net.officefloor.hq.app.quickadd;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The quick-add bar: a person's name (required, as on the person form) and a claim amount (as on
 * the claim form: a number with up to two decimals, 0.00 or more).
 */
public record QuickAddRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount) {
}
