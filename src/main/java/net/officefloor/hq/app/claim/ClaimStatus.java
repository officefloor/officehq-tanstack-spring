package net.officefloor.hq.app.claim;

/**
 * A claim's status: it starts as DRAFT, can be opened (OPEN) and then settled (SETTLED); a clerk's
 * settle of a claim due above the clerk limit makes it PENDING instead, until a steward approves it
 * (SETTLED) or rejects it (back to OPEN). A DRAFT, OPEN or PENDING claim can be voided (VOID); a
 * SETTLED one only by a steward within 7 days of its settlement. VOID is final. A DRAFT can be deleted (DELETED), and restored to DRAFT on the
 * sheet-today it was deleted; a DELETED claim counts nowhere. OPEN, PENDING and SETTLED claims count.
 * A claim opened with a due above the review threshold goes to REVIEW instead of OPEN (no number
 * yet) until a steward reviews it (OPEN); a REVIEW claim counts in no total and can only be voided.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED, REVIEW;

    /** Whether a claim in this status counts toward claimed, due-total and every total. */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether a claim in this status is still open to be paid: OPEN or PENDING. Such a claim goes
     *  overdue, bears the late charge and is taken out of the totals by a hold. */
    public boolean isOutstanding() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to the given one. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT || this == PENDING || this == REVIEW;
            case PENDING -> this == OPEN;
            case SETTLED -> this == OPEN || this == PENDING;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == SETTLED || this == REVIEW;
            case DRAFT -> this == DELETED;
            case DELETED -> this == DRAFT;
            case REVIEW -> this == DRAFT;
        };
    }
}
