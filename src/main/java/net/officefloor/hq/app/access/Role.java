package net.officefloor.hq.app.access;

/**
 * A user's role on a sheet: a clerk (the default for any name), a steward, a viewer (sees
 * everything, changes nothing), or a restricted user (acts as a clerk, but the people list shows
 * only the people of the crews they lead or belong to, and themselves).
 */
public enum Role {
    CLERK, STEWARD, VIEWER, RESTRICTED;

    /** The role as the screen and audit show it: lower case. */
    public String label() {
        return name().toLowerCase();
    }

    /** The role with this label (outer spaces ignored), or null when there is none. */
    public static Role of(String label) {
        String l = label == null ? "" : label.strip();
        for (Role r : values()) {
            if (r.label().equals(l)) {
                return r;
            }
        }
        return null;
    }
}
