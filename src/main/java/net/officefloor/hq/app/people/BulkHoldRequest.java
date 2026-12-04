package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Hold the selected people together from a date (yyyy-mm-dd; blank: the sheet's today) to an
 * optional to-date (blank: open ended).
 */
public record BulkHoldRequest(@NotNull List<Long> personIds, String from, String to) {
}
