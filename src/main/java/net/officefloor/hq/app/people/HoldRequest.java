package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;

/** Put a person on hold (true) or take them off hold (false). */
public record HoldRequest(@NotNull Boolean held) {
}
