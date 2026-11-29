package net.officefloor.hq.app.claims;

/**
 * Where a claim is in its life: added as DRAFT, opened, then settled; a clerk settling one whose due is above the clerk
 * limit puts it PENDING instead, until a steward approves it (SETTLED) or rejects it (back to OPEN). A DRAFT, OPEN or
 * PENDING claim may be voided, and a steward may void a SETTLED one within days of its settlement. VOID is final. A DRAFT claim may be DELETED (counted nowhere, not edited, opened or voided) and restored to DRAFT on the
 * sheet-today it was deleted. Only OPEN, PENDING and SETTLED claims count toward the totals.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED;

    /** Whether a claim in this status counts toward the totals (and is bound by a statement). */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether a claim in this status is open: OPEN, or PENDING (open while it waits for approval). */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to {@code next}. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case PENDING -> this == OPEN;
            case SETTLED -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING;
            case DELETED -> this == DRAFT;
            case DRAFT -> this == DELETED;
        };
    }
}
