package net.officefloor.hq.app.settings;

import java.util.Arrays;
import java.util.Optional;

/** The role a sheet gives a user name: every name is a clerk unless made a steward, a viewer (who sees everything and
 *  changes nothing) or restricted (a clerk who sees on the people list only the people of the crews they lead or belong
 *  to, and themselves). */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

    /** The role whose permissions this one takes: a restricted user may do what a clerk may. */
    public Role acting() {
        return this == RESTRICTED ? CLERK : this;
    }

    /** Whether this role may change anything on a sheet: a viewer may not. */
    public boolean mayChange() {
        return this != VIEWER;
    }

    /** As shown and stored: lower case. */
    public String label() {
        return name().toLowerCase();
    }

    public static Optional<Role> of(String label) {
        return Arrays.stream(values()).filter(r -> r.label().equals(label)).findFirst();
    }
}
