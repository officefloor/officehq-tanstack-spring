package net.officefloor.hq.app.claim;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 * VOID, and a steward may void a SETTLED one within 7 days of its settlement. A clerk settling a claim above the clerk limit makes it PENDING instead: a steward then
 * approves it (SETTLED) or rejects it (back to OPEN).
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID;

    /** Whether a claim in this status may move to {@code next} by opening, settling or voiding it. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED, PENDING -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING;
            case DRAFT -> false;
        };
    }

    /** Whether the claim is open: OPEN, or PENDING (awaiting a steward), which is handled like OPEN. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Only OPEN, PENDING and SETTLED claims count toward claimed, due-total and every total. */
    public boolean counts() {
        return isOpen() || this == SETTLED;
    }

}
