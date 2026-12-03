package net.officefloor.hq.app.templates;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The template form: a name (required, trimmed), an amount as the claim form takes one for a new
 * claim that corrects nothing (a number with up to two decimals, 0.00 or more) and a note (may be empty).
 */
public record TemplateRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount,
        @Size(max = 1000) String note) {
}
