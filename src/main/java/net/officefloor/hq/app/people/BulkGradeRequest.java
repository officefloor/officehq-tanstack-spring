package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;

/**
 * Give the selected people a grade (A, B or C) together, from a date (yyyy-mm-dd; blank: the
 * sheet's today).
 */
public record BulkGradeRequest(
        @NotNull List<Long> personIds,
        @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
        String from) {
}
