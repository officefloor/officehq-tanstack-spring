package net.officefloor.hq.app.bulk;

import java.util.Collection;
import java.util.HashSet;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Voids a selection of claims together. Each claim is voided exactly as its row's void does, as its
 * own change (its CLAIM_VOIDED line and figures), in list order: people by their place in the list,
 * each person's claims newest first. A claim that cannot be voided is left as it is and counted as
 * refused.
 */
@Service
public class BulkVoidService {

    /** How many of the selected claims were voided and how many refused. */
    public record Result(int voided, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;

    public BulkVoidService(ClaimService claims, PersonService people, RollupService rollup,
            SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    public Result voidClaims(String sheet, String user, Collection<Long> ids, String reason) {
        int selected = new HashSet<>(ids).size();
        if (sheets.archived(sheet)) {
            return new Result(0, selected); // nothing changes on an archived sheet
        }
        int voided = 0;
        for (Claim c : BulkClaims.ordered(claims, people, sheet, ids)) {
            try {
                rollup.change(sheet, user,
                        () -> claims.changeStatus(sheet, user, c.getPersonId(), c.getId(), ClaimStatus.VOID, reason));
                voided++;
            } catch (RuntimeException refused) {
                // left as it is
            }
        }
        return new Result(voided, selected - voided);
    }
}
