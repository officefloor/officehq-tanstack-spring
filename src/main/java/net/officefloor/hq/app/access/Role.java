package net.officefloor.hq.app.access;

/**
 * A user's role on a sheet: a clerk (the default for any name), a steward, or a viewer (sees
 * everything, changes nothing).
 */
public enum Role {
    CLERK, STEWARD, VIEWER;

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
