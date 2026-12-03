package net.officefloor.hq.app.session;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/** The people-list columns to switch off on the signed-in user's screen for a sheet. */
public record ColumnsRequest(@NotNull List<@NotNull @Pattern(regexp = "[a-z][a-z-]{0,39}") String> hidden) {
}
