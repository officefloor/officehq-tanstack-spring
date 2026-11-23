package net.officefloor.hq.app.role;

import java.util.Locale;
import java.util.Optional;

/** The role a user name has on a sheet; any name not given one is a clerk. A viewer sees the
 *  sheet but may change nothing on it. A restricted user acts as a clerk, but the people list
 *  shows them only the people of the crews they lead or belong to (by the person with their name)
 *  and that person themselves; every other figure stays over the whole sheet. */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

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
