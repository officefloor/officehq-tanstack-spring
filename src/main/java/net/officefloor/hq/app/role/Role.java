package net.officefloor.hq.app.role;

/** A user's role on a sheet: a clerk (the default for any name), a steward, a viewer
 * (who sees everything and may change nothing), or restricted (a clerk in every rule, whose people
 * list shows only the people of the crews they lead or belong to, and themselves). */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

    /** The role as it is stored and shown: lower case. */
    public String code() {
        return name().toLowerCase();
    }

    /** The role with this code, or null when there is none. */
    public static Role of(String code) {
        for (Role r : values()) {
            if (r.code().equals(code)) {
                return r;
            }
        }
        return null;
    }
}
