package net.officefloor.hq.app.claim;

/**
 * A claim's status. Only OPEN, PENDING and SETTLED claims count toward any total. A PENDING claim
 * is one a clerk settled above the clerk limit, awaiting a steward's approval (to SETTLED) or
 * rejection (back to OPEN); in every other way it is handled like an OPEN one.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID;

    /** Whether a claim in this status is open: OPEN, or PENDING approval. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to {@code next} by an open, settle or void. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED, PENDING -> this == OPEN;
            case VOID -> this == DRAFT || isOpen();
            case DRAFT -> false;
        };
    }
}
