package net.officefloor.hq.app.role;

/** A user's role on a sheet: a clerk (the default for any name) or a steward. */
public enum Role {
    CLERK, STEWARD;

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
