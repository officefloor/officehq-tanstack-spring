package net.officefloor.hq.app.periods;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The period form: a name (required), a from- and to-date (yyyy-MM-dd; blank from: the sheet's
 * today) and a cap on each person's OPEN or PENDING claims in it (a whole number of at least 1;
 * blank: none).
 */
public record PeriodRequest(
        @NotBlank @Size(max = 200) String name,
        String from,
        @NotBlank String to,
        String cap) {
}
