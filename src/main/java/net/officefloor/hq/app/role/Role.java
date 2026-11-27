package net.officefloor.hq.app.role;

import java.util.Arrays;
import java.util.Optional;

/** A user's role on a sheet: a clerk (the default for any name) or a steward. */
public enum Role {
    CLERK, STEWARD;

    /** The role as stored and shown: its lower-case name. */
    public String code() {
        return name().toLowerCase();
    }

    public static Optional<Role> parse(String code) {
        return Arrays.stream(values()).filter(r -> r.code().equals(code)).findFirst();
    }
}
