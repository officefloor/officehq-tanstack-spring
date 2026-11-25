package net.officefloor.hq.app.claim;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 * VOID. A clerk settling a claim above the clerk limit makes it PENDING instead: a steward then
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

    /** Whether a claim in this status counts for a person who is (or is not) held: a held person's open claims do not. */
    public boolean countsFor(boolean held) {
        return held ? this == SETTLED : counts();
    }
}
