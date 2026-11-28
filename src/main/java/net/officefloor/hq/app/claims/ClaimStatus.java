package net.officefloor.hq.app.claims;

/**
 * Where a claim is in its life: added as DRAFT, opened, then settled; a DRAFT or OPEN claim may be
 * voided. SETTLED and VOID are final. Only OPEN and SETTLED claims count toward the totals.
 */
public enum ClaimStatus {
    DRAFT, OPEN, SETTLED, VOID;

    /** Whether a claim in this status counts toward the totals (and is bound by a statement). */
    public boolean counts() {
        return this == OPEN || this == SETTLED;
    }

    /** Whether a claim in this status may move to {@code next}. */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN;
            case DRAFT -> false;
        };
    }
}
