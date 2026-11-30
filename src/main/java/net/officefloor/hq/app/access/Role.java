package net.officefloor.hq.app.access;

/** A user's role on a sheet: a clerk (the default) settles a claim only within the clerk limit;
 *  a steward settles any. */
public enum Role {
    clerk, steward;

    /** The role named exactly, or null when there is none by that name. */
    public static Role parse(String name) {
        for (Role r : values()) {
            if (r.name().equals(name)) {
                return r;
            }
        }
        return null;
    }
}
