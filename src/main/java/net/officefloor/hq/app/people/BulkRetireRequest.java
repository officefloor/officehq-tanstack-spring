package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** Retire the selected people together from a date (yyyy-mm-dd; blank: the sheet's today). */
public record BulkRetireRequest(@NotNull List<Long> personIds, String date) {
}
