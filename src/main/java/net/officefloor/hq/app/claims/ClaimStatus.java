package net.officefloor.hq.app.claims;

/**
 * A claim's status: it starts as DRAFT, is opened (OPEN) and then settled (SETTLED). A clerk's
 * settle of a claim whose due is above the clerk limit makes it PENDING instead: a steward then
 * approves it (SETTLED) or rejects it (back to OPEN). A DRAFT, OPEN or PENDING claim can be voided
 * (VOID); so can a SETTLED one, by a steward within 7 days of its settlement (see ClaimService).
 * VOID is final. A DRAFT can be deleted (DELETED) and, on the same sheet-today, restored to
 * DRAFT (see ClaimService). Only OPEN, PENDING and SETTLED claims count.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED;

    /** Whether a claim in this status may move to {@code next} (settle, approve, reject and restore aside). */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == SETTLED;
            case DELETED -> this == DRAFT;
            case PENDING, DRAFT -> false;
        };
    }

    /** Whether the claim is open in every total: OPEN or PENDING. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }
}
