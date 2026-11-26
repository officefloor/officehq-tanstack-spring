package net.officefloor.hq.app.claim;

/**
 * A claim's status. Only OPEN, PENDING and SETTLED claims count toward any total. A PENDING claim
 * is one a clerk settled above the clerk limit, awaiting a steward's approval (to SETTLED) or
 * rejection (back to OPEN); in every other way it is handled like an OPEN one.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID,
    /** A deleted draft: counts nowhere and cannot be edited, opened or voided; restored to DRAFT on the day it was deleted. */
    DELETED,
    /**
     * A claim opened with its due above the review threshold in force on its date: it waits, with no number,
     * for a steward's review to become OPEN. Counts in no total; cannot be edited, settled or split; can be voided.
     */
    REVIEW;

    /** Whether a claim in this status is open: OPEN, or PENDING approval. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to {@code next} by an open, settle or void. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED, PENDING -> this == OPEN;
            case VOID -> this == DRAFT || this == REVIEW || isOpen();
            case DRAFT, DELETED, REVIEW -> false;
        };
    }
}
