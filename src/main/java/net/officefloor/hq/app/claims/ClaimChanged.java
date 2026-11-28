package net.officefloor.hq.app.claims;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/**
 * A claim added to, edited on, or changing status on a sheet: the person's name, the amount as shown
 * (two decimals), the date, and — when the claim has one — its number; a settled claim also carries the
 * due it was settled at.
 */
public record ClaimChanged(String event, String sheetId, String user, String person, String amount, String date,
                           Integer number, String due)
        implements SheetChange {

    static ClaimChanged added(String user, String person, Claim c) {
        return of("CLAIM_ADDED", user, person, c, c.getNumber());
    }

    static ClaimChanged edited(String user, String person, Claim c) {
        return of("CLAIM_EDITED", user, person, c, c.getNumber());
    }

    /**
     * A claim moved to {@code status}: CLAIM_OPENED, CLAIM_SETTLED or CLAIM_VOIDED, carrying
     * the claim's number (a voided claim keeps the number it had).
     */
    static ClaimChanged statusChanged(String user, String person, Claim c) {
        Integer number = c.getNumber();
        String event = switch (c.getStatus()) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalArgumentException("a claim never returns to DRAFT");
        };
        ClaimChanged change = of(event, user, person, c, number);
        if (c.getStatus() != ClaimStatus.SETTLED) return change;
        // a settled claim's line ends with the due it was settled at; n/a when its grade had no rate
        String due = c.getSettledDue() == null ? "n/a" : c.getSettledDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        return new ClaimChanged(change.event(), change.sheetId(), user, person, change.amount(), change.date(), number, due);
    }

    private static ClaimChanged of(String event, String user, String person, Claim c, Integer number) {
        return new ClaimChanged(event, c.getSheetId(), user, person,
                c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate().toString(), number, null);
    }

    @Override
    public String fields() {
        return "person=" + person + " amount=" + amount + " date=" + date
                + (number == null ? "" : " number=" + number)
                + (due == null ? "" : " due=" + due);
    }
}
