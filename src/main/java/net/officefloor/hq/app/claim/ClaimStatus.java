package net.officefloor.hq.app.claim;

/**
 * A claim's status: DRAFT, then OPEN, then SETTLED; a clerk's settle above the clerk limit leaves
 * it PENDING until a steward approves it (SETTLED) or rejects it (back to OPEN). A DRAFT, OPEN or
 * PENDING claim can be VOID; a steward may also void a SETTLED claim within a week of its settlement.
 * A DRAFT can be DELETED (counting nowhere), and restored to DRAFT on the sheet-today it was deleted.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED;

    /** Whether a claim in this status counts toward claimed and what is due. */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether the claim is still open: OPEN or PENDING (goes overdue, is left out while its person is on hold). */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to the next. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT || this == PENDING;
            case PENDING -> this == OPEN;
            case SETTLED -> this == OPEN || this == PENDING;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == SETTLED;
            case DELETED -> this == DRAFT;
            case DRAFT -> this == DELETED;
        };
    }
}
