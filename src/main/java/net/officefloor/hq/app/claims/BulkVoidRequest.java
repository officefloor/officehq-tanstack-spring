package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** The claims selected to be voided together, by id, and the reason from the sheet's list (blank: none). */
public record BulkVoidRequest(@NotNull List<@NotNull Long> claimIds, String reason) {
}
