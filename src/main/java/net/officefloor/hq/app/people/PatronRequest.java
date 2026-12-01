package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;

/** Name another person on the sheet (by id) as a patron. */
public record PatronRequest(@NotNull Long patronId) {
}
