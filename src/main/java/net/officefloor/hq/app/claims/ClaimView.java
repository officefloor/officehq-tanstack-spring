package net.officefloor.hq.app.claims;

/**
 * A claim as the screen sees it; the amount always with two decimals; number null when none;
 * settledDue the due fixed when it was settled (two decimals), null when not settled or n/a;
 * openedBy the user who opened it, null when never opened; stated whether the person's last
 * statement bound it, statedDue the figure it was bound to (null when unbound or n/a); corrects
 * the number of the settled claim a correction corrects, null for any other claim; dueBy the
 * due-by (yyyy-MM-dd) fixed when the claim was created.
 */
public record ClaimView(long id, long personId, String amount, String date, String note, String status,
        String number, String settledDue, String openedBy, boolean stated, String statedDue,
        String corrects, String dueBy) {

    public static ClaimView of(Claim claim) {
        return new ClaimView(claim.getId(), claim.getPersonId(), claim.getAmount().toPlainString(),
                claim.getDate().toString(), claim.getNote(),
                claim.getStatus().name(), claim.getNumber(),
                claim.getSettledDue() == null ? null : claim.getSettledDue().toPlainString(),
                claim.getOpenedBy(), claim.isStated(),
                claim.getStatedDue() == null ? null : claim.getStatedDue().toPlainString(),
                claim.getCorrects(), claim.getDueBy().toString());
    }
}
