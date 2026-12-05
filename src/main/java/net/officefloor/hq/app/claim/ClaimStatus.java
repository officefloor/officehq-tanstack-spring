package net.officefloor.hq.app.claim;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim can
 * be VOID, and so can a SETTLED claim (a steward, within a week of its settlement). A clerk settling an OPEN claim above the clerk limit makes it PENDING instead: a steward
 * then approves it (SETTLED) or rejects it (back to OPEN). A DRAFT claim can be DELETED, and restored
 * to DRAFT on the same sheet-today; a DELETED claim counts nowhere. A DRAFT claim whose due is above
 * the review threshold in force on its date goes to REVIEW when opened: a steward's review makes it
 * OPEN; until then it counts nowhere, cannot be edited, settled or split, and can be voided.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED, REVIEW;

    /** Whether a claim in this status may move to {@code next}. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT || this == PENDING || this == REVIEW;
            case REVIEW -> this == DRAFT;
            case PENDING -> this == OPEN;
            case SETTLED -> this == OPEN || this == PENDING;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == SETTLED || this == REVIEW;
            case DRAFT -> this == DELETED;
            case DELETED -> this == DRAFT;
        };
    }

    /** Whether a claim in this status counts toward claimed, due-total and the totals. */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether a claim in this status is open (OPEN or PENDING): it goes overdue, bears the late charge, and a hold takes it out of the totals. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status is bound by its person's latest statement (a PENDING claim shows its live figure). */
    public boolean isBound() {
        return this != PENDING;
    }
}
