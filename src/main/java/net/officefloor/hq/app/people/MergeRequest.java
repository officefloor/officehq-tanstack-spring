package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotNull;

/** Merge the person into another person on the sheet (by id). */
public record MergeRequest(@NotNull Long intoId) {
}
