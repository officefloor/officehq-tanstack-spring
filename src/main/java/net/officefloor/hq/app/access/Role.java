package net.officefloor.hq.app.access;

/** A user's role on a sheet. Any name not given one is a clerk. */
public enum Role {
    /** Settles a claim outright only when its due is at or below the sheet's clerk limit; above it, the claim goes PENDING. */
    clerk,
    /** Settles any claim (other than one they opened), and approves or rejects a PENDING one. */
    steward,
    /** Sees every screen and figure, and changes nothing: every change they ask for is refused. */
    viewer;

    /** The role named, or null when there is no such role. */
    public static Role parse(String name) {
        for (Role r : values()) {
            if (r.name().equals(name)) {
                return r;
            }
        }
        return null;
    }
}
