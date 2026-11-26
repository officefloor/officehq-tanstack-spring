package net.officefloor.hq.app.claim;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 * VOID, and a steward may void a SETTLED one within 7 days of its settlement. A clerk settling a claim above the clerk limit makes it PENDING instead: a steward then
 * approves it (SETTLED) or rejects it (back to OPEN). A DRAFT claim may be DELETED, and restored to DRAFT
 * on the sheet-today it was deleted; a DELETED claim counts nowhere. A claim opened whose due is above the
 * review threshold in force on its date goes to REVIEW instead (counting nowhere, voidable);
 * a steward's review makes it OPEN. A claim takes its number only when it is SETTLED (settled or approved).
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED, REVIEW;

    /** Whether a claim in this status may move to {@code next} by opening, settling or voiding it. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED, PENDING -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == REVIEW;
            case REVIEW -> this == DRAFT;
            case DRAFT, DELETED -> false;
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
