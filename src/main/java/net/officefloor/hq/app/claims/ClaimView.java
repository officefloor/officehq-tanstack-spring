package net.officefloor.hq.app.claims;

/**
 * A claim as the screen sees it; the amount always with two decimals; number null when none;
 * settledDue the due fixed when it was settled (two decimals), null when not settled or n/a;
 * openedBy the user who opened it, null when never opened.
 */
public record ClaimView(long id, long personId, String amount, String date, String note, String status,
        Long number, String settledDue, String openedBy) {

    static ClaimView of(Claim claim) {
        return new ClaimView(claim.getId(), claim.getPersonId(), claim.getAmount().toPlainString(),
                claim.getDate().toString(), claim.getNote(),
                claim.getStatus().name(), claim.getNumber(),
                claim.getSettledDue() == null ? null : claim.getSettledDue().toPlainString(),
                claim.getOpenedBy());
    }
}
