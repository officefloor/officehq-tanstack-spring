package net.officefloor.hq.app.claim;

import java.util.Set;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 * VOID. A DRAFT may be DELETED, and restored to DRAFT on the same sheet-today. An OPEN claim a clerk settles above the clerk limit is PENDING a steward's approval: approved it
 * becomes SETTLED, rejected it goes back to OPEN.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED;

    /** Whether a claim in this status may move to the given one. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (this) {
            case DRAFT -> next == OPEN || next == VOID || next == DELETED;
            case OPEN -> next == SETTLED || next == PENDING || next == VOID;
            case PENDING -> next == SETTLED || next == OPEN || next == VOID;
            case DELETED -> next == DRAFT;
            case SETTLED, VOID -> false;
        };
    }

    /** Whether a claim in this status is open: OPEN, or PENDING (handled like OPEN in every total). */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether claims in this status count toward claimed and due totals. */
    public boolean counts() {
        return COUNTED.contains(this);
    }

    private static final Set<ClaimStatus> COUNTED = Set.of(OPEN, PENDING, SETTLED);
}
