package net.officefloor.hq.app.role;

import java.util.Arrays;
import java.util.Optional;

/**
 * A user's role on a sheet: a clerk (the default for any name), a steward, a viewer (who sees
 * everything and can change nothing), or restricted (a clerk who sees on the people list only the
 * people of the crews they lead or belong to, and themselves; every other figure stays over everyone).
 */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

    /** The role as stored and shown: its lower-case name. */
    public String code() {
        return name().toLowerCase();
    }

    public static Optional<Role> parse(String code) {
        return Arrays.stream(values()).filter(r -> r.code().equals(code)).findFirst();
    }
}
