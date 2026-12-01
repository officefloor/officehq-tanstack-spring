package net.officefloor.hq.app.periods;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The period form: a name (required) and a from- and to-date (yyyy-MM-dd; blank from: the sheet's today). */
public record PeriodRequest(
        @NotBlank @Size(max = 200) String name,
        String from,
        @NotBlank String to) {
}
