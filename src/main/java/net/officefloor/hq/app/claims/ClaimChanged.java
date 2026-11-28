package net.officefloor.hq.app.claims;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A claim added to, or edited on, a sheet: the person's name, the amount as shown (two decimals), the date. */
public record ClaimChanged(String event, String sheetId, String user, String person, String amount, String date)
        implements SheetChange {

    static ClaimChanged added(String user, String person, Claim c) {
        return of("CLAIM_ADDED", user, person, c);
    }

    static ClaimChanged edited(String user, String person, Claim c) {
        return of("CLAIM_EDITED", user, person, c);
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
