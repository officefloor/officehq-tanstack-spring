package net.officefloor.hq.app.session;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A locale to save for the signed-in user: one of the supported locales. */
public record LocaleRequest(@NotNull @Pattern(regexp = "en|de") String locale) {
}
