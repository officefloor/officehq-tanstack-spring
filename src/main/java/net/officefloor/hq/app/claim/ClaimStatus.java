package net.officefloor.hq.app.claim;

/**
 * A claim's status: DRAFT → OPEN → SETTLED; DRAFT, OPEN or PENDING → VOID. A clerk settling an OPEN
 * claim whose due is above the clerk limit sends it to PENDING instead; a steward then approves it
 * (→ SETTLED) or rejects it (→ OPEN). VOID is final; a steward may still void a SETTLED claim within
 * a few days of its settlement (checked by the claim service, not by {@link #canMoveTo}).
 */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID;

    /** Whether a claim in this status may move to {@code next} by a plain status change (open,
     *  settle, void). PENDING is reached only by settling; approving and rejecting a PENDING claim
     *  are their own actions. */
    public boolean canMoveTo(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING;
            case DRAFT, PENDING -> false;
        };
    }

    /** Whether a claim in this status counts toward claimed and due totals. */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether a claim in this status is still open: OPEN, or PENDING a steward's approval. An open
     *  claim goes overdue, bears the late charge and is taken out of the totals by a hold. */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }
}
