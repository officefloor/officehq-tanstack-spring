package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.asof.AsOfReader;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Settles a claim as of a date on or before the sheet's today: exactly as settling does, except
 * that the figure frozen is the claim's due as it stood at the end of that date, as the as-of view
 * works it out (the changes made while the sheet's today was on or before it, with it as today).
 * Refused (409), changing nothing, for a date after today or a claim that did not exist then.
 * <p>
 * Not transactional itself: the due as of the date is worked out in its own transaction on the
 * as-of scratch database, and the settle in another on the store.
 */
@Service
public class SettleAsOfService {

    /** The claim's due as it stood (none: no figure then); a claim that did not exist then has none of these. */
    public record DueThen(BigDecimal due) {}

    private final ClaimService claims;
    private final SheetService sheets;
    private final AsOfReader asOf;

    public SettleAsOfService(ClaimService claims, SheetService sheets, AsOfReader asOf) {
        this.claims = claims;
        this.sheets = sheets;
        this.asOf = asOf;
    }

    public Claim settle(String sheetId, String user, Long id, LocalDate on) {
        LocalDate today = sheets.today(sheetId);
        if (today == null || on.isAfter(today)) {
            throw new SettleAsOfException("Claim " + id + " cannot be settled as of " + on
                    + ": the date is after the sheet's today (" + today + ")");
        }
        DueThen then = asOf.read(sheetId, on, () -> claims.dueThen(sheetId, id))
                .orElseThrow(() -> new SettleAsOfException("Claim " + id + " did not exist on " + on
                        + ": it cannot be settled as of then"));
        return claims.settleAsOf(sheetId, user, id, on, then.due());
    }
}
