package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** The claims selected to be re-dated together, by id, and the date they move to. */
public record BulkRedateRequest(@NotNull List<@NotNull Long> claimIds, String date) {
}
