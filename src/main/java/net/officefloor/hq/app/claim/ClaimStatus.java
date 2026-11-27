package net.officefloor.hq.app.claim;

import java.util.Set;

/** Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT or OPEN claim may be VOID. */
public enum ClaimStatus {
    DRAFT, OPEN, SETTLED, VOID;

    /** Whether a claim in this status may move to the given one. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (this) {
            case DRAFT -> next == OPEN || next == VOID;
            case OPEN -> next == SETTLED || next == VOID;
            case SETTLED, VOID -> false;
        };
    }

    /** Whether claims in this status count toward claimed and due totals. */
    public boolean counts() {
        return COUNTED.contains(this);
    }

    private static final Set<ClaimStatus> COUNTED = Set.of(OPEN, SETTLED);
}
