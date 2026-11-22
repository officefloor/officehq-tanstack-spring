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
 * Opens a selection of claims together. Each claim is opened as its own change (its own audit
 * lines and figures), in list order: people in the order they were added, each person's claims
 * newest first. A claim that cannot be opened is left as it is and counted as refused.
 */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened and how many refused. */
    public record Result(int opened, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;

    public BulkOpenService(ClaimService claims, PersonService people, RollupService rollup,
            SheetService sheets) {
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
    }

    public Result open(String sheet, String user, Collection<Long> ids) {
        if (sheets.archived(sheet)) {
            return new Result(0, new HashSet<>(ids).size()); // nothing changes on an archived sheet
        }
        int opened = BulkClaims.apply(claims, people, rollup, sheet, user, ids, ClaimStatus.OPEN);
        return new Result(opened, new HashSet<>(ids).size() - opened);
    }
}
