package net.officefloor.hq.app.claims;

/** A claim as the screen sees it; the amount always with two decimals; number null when none. */
public record ClaimView(long id, long personId, String amount, String date, String note, String status,
        Long number) {

    static ClaimView of(Claim claim) {
        return new ClaimView(claim.getId(), claim.getPersonId(), claim.getAmount().toPlainString(),
                claim.getDate().toString(), claim.getNote(),
                claim.getStatus().name(), claim.getNumber());
    }
}
