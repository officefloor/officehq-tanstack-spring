package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;

/** The person on the sheet a claim is moved to, by id. */
public record ReassignRequest(@NotNull Long personId) {
}
