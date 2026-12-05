package net.officefloor.hq.app.settings;

import java.util.Optional;

/**
 * The role a user name holds on a sheet. Any name without one is a clerk. A viewer sees everything and can change nothing.
 * A restricted user acts as a clerk, but the people list shows them only the people of the crews they lead or belong to
 * (by the person with the user's name) and that person themselves.
 */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

    /** The role as it is written (lower case). */
    public String value() {
        return name().toLowerCase();
    }

    /** The role written this way; empty when it is not a role. */
    public static Optional<Role> parse(String value) {
        for (Role r : values()) {
            if (r.value().equals(value)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }
}
