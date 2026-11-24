package net.officefloor.hq.app.claim;

/** Where a claim is in its life: DRAFT, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 *  VOID, and a steward may void a SETTLED claim within 7 days of its settlement. A clerk's settle above the clerk limit leaves an OPEN claim PENDING until a steward approves
 *  it (SETTLED) or rejects it (back to OPEN). A DRAFT claim may be DELETED (counting nowhere), and
 *  restored to a DRAFT on the sheet's today it was deleted. A claim whose due is above the review
 *  threshold in force on its date goes to REVIEW when opened, until a steward reviews it (OPEN); a
 *  REVIEW claim counts in no total and may be voided. */
public enum ClaimStatus {
    DRAFT, OPEN, PENDING, SETTLED, VOID, DELETED, REVIEW;

    /** Whether a claim in this status counts toward claimed, due-total and every total. */
    public boolean counts() {
        return this == OPEN || this == PENDING || this == SETTLED;
    }

    /** Whether a claim in this status is open in every total: OPEN or PENDING (it goes overdue,
     *  bears the late charge, and a hold takes it out of the totals). */
    public boolean isOpen() {
        return this == OPEN || this == PENDING;
    }

    /** Whether a claim in this status may move to the given one (by open, settle or void; approving
     *  and rejecting a PENDING claim are their own moves). */
    public boolean canBecome(ClaimStatus next) {
        return switch (next) {
            case OPEN -> this == DRAFT;
            case SETTLED -> this == OPEN;
            case VOID -> this == DRAFT || this == OPEN || this == PENDING || this == SETTLED || this == REVIEW;
            case DRAFT, PENDING, DELETED, REVIEW -> false;
        };
    }
}
