package net.officefloor.hq.app.role;

import java.util.Arrays;
import java.util.Optional;

/**
 * A user's role on a sheet: a clerk (the default for any name), a steward, or a viewer (who sees
 * everything and can change nothing).
 */
public enum Role {
    CLERK, STEWARD, VIEWER;

    /** The role as stored and shown: its lower-case name. */
    public String code() {
        return name().toLowerCase();
    }

    public static Optional<Role> parse(String code) {
        return Arrays.stream(values()).filter(r -> r.code().equals(code)).findFirst();
    }
}
