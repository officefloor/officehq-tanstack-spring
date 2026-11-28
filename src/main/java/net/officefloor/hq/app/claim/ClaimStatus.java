package net.officefloor.hq.app.claim;

import java.util.Set;

/**
 * Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 * VOID. A DRAFT may be DELETED, and restored to DRAFT on the same sheet-today. An OPEN claim a clerk settles above the clerk limit is PENDING a steward's approval: approved it
 * becomes SETTLED, rejected it goes back to OPEN. A DRAFT opened with a due above the review threshold
 * goes to REVIEW instead: a steward's review makes it OPEN; it may also be VOID.
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED,
    /** Opened with a due above the review threshold: waits for a steward's review to become OPEN; counts nowhere. */
    REVIEW;

    /** Whether a claim in this status may move to the given one. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (this) {
            case DRAFT -> next == OPEN || next == REVIEW || next == VOID || next == DELETED;
            case REVIEW -> next == OPEN || next == VOID;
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
