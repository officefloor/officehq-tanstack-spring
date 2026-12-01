package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** The claims selected to be opened or settled together, by id. */
public record BulkOpenRequest(@NotNull List<@NotNull Long> claimIds) {
}
