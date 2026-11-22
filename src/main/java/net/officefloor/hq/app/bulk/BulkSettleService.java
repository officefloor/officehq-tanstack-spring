package net.officefloor.hq.app.bulk;

import java.util.Collection;
import java.util.HashSet;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Settles a selection of claims together, each by exactly the rules of settling one claim, in list
 * order. A claim that goes to PENDING (a clerk above the clerk limit) counts as settled; a claim
 * that cannot be settled is left as it is and counted as refused.
 */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled and how many refused. */
    public record Result(int settled, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;

    public BulkSettleService(ClaimService claims, PersonService people, RollupService rollup,
            SheetService sheets) {
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
    }

    /** The number of the sheet's last settle batch; null when there has been none. */
    public Integer lastBatch(String sheet) {
        return sheets.lastSettleBatch(sheet);
    }

    public Result settle(String sheet, String user, Collection<Long> ids) {
        if (sheets.archived(sheet)) {
            return new Result(0, new HashSet<>(ids).size()); // nothing changes on an archived sheet
        }
        // the first claim to go through opens the sheet's next batch; each one that does is marked with it
        int[] batch = {0};
        int settled = BulkClaims.apply(claims, people, rollup, sheet, user, ids, ClaimStatus.SETTLED, c -> {
            if (batch[0] == 0) {
                batch[0] = sheets.nextSettleBatch(sheet);
            }
            claims.markSettleBatch(c, batch[0]);
        });
        return new Result(settled, new HashSet<>(ids).size() - settled);
    }
}
