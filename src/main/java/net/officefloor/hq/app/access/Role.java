package net.officefloor.hq.app.access;

/** A user's role on a sheet: a clerk (the default) settles a claim only within the clerk limit;
 *  a steward settles any; a viewer sees everything and may change nothing; a restricted user may do
 *  what a clerk does, but sees on the people list only the people of the crews they lead or belong to
 *  (by the person with the user's name) and that person. */
public enum Role {
    clerk, steward, viewer, restricted;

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
