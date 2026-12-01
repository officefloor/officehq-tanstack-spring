package net.officefloor.hq.app.access;

import jakarta.validation.constraints.Pattern;

/** The settings form: the clerk limit (0.00 or more, up to two decimals; blank: no limit). */
public record SettingsRequest(
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String clerkLimit) {
}
