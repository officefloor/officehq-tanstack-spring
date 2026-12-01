package net.officefloor.hq.app.sheet;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Change a sheet's today to this date (yyyy-MM-dd). */
public record SetTodayRequest(@NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String today) {
}
