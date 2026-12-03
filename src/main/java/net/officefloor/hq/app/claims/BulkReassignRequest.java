package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** The claims selected to be moved together, by id, and the person on the sheet they move to. */
public record BulkReassignRequest(@NotNull List<@NotNull Long> claimIds, @NotNull Long personId) {
}
