package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The row's grade select: the grade (A, B or C) to record from the sheet's today, and the version
 * of the person the row showed.
 */
public record InlineGradeRequest(
        @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
        @NotNull Long version) {
}
