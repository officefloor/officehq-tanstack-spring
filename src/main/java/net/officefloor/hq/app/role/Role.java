package net.officefloor.hq.app.role;

import java.util.Locale;
import java.util.Optional;

/** The role a user name has on a sheet; any name not given one is a clerk. A viewer sees the
 *  sheet but may change nothing on it. */
public enum Role {
    CLERK, STEWARD, VIEWER;

    /** The role as stored, shown and audited (lower case). */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The role named by a code (case and surrounding space ignored), if it is one. */
    public static Optional<Role> parse(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String c = code.trim().toLowerCase(Locale.ROOT);
        for (Role r : values()) {
            if (r.code().equals(c)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }
}
