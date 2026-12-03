package net.officefloor.hq.app.holidays;

import jakarta.validation.constraints.NotBlank;

/** The holiday entry: a date (yyyy-MM-dd). */
public record HolidayRequest(@NotBlank String date) {
}
