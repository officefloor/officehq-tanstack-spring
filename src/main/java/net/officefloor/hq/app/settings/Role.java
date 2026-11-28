package net.officefloor.hq.app.settings;

import java.util.Arrays;
import java.util.Optional;

/** The role a sheet gives a user name: every name is a clerk unless made a steward. */
public enum Role {
    CLERK, STEWARD;

    /** As shown and stored: lower case. */
    public String label() {
        return name().toLowerCase();
    }

    public static Optional<Role> of(String label) {
        return Arrays.stream(values()).filter(r -> r.label().equals(label)).findFirst();
    }
}
