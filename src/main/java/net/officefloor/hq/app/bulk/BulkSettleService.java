package net.officefloor.hq.app.bulk;

import java.util.Collection;
import java.util.HashSet;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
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

    public BulkSettleService(ClaimService claims, PersonService people, RollupService rollup) {
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
    }

    public Result settle(String sheet, String user, Collection<Long> ids) {
        int settled = BulkClaims.apply(claims, people, rollup, sheet, user, ids, ClaimStatus.SETTLED);
        return new Result(settled, new HashSet<>(ids).size() - settled);
    }
}
