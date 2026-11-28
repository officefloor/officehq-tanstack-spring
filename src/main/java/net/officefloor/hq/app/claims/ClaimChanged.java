package net.officefloor.hq.app.claims;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A claim added to, edited on, or changing status on a sheet: the person's name, the amount as shown (two decimals), the date. */
public record ClaimChanged(String event, String sheetId, String user, String person, String amount, String date)
        implements SheetChange {

    static ClaimChanged added(String user, String person, Claim c) {
        return of("CLAIM_ADDED", user, person, c);
    }

    static ClaimChanged edited(String user, String person, Claim c) {
        return of("CLAIM_EDITED", user, person, c);
    }

    /** A claim moved to {@code status}: CLAIM_OPENED, CLAIM_SETTLED or CLAIM_VOIDED. */
    static ClaimChanged statusChanged(String user, String person, Claim c) {
        String event = switch (c.getStatus()) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalArgumentException("a claim never returns to DRAFT");
        };
        return of(event, user, person, c);
    }

    private static ClaimChanged of(String event, String user, String person, Claim c) {
        return new ClaimChanged(event, c.getSheetId(), user, person,
                c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate().toString());
    }

    @Override
    public String fields() {
        return "person=" + person + " amount=" + amount + " date=" + date;
    }
}
