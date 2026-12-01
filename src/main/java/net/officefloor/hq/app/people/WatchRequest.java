package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;

/** Start (true) or stop (false) watching a person as the signed-in user. */
public record WatchRequest(@NotNull Boolean on) {
}
