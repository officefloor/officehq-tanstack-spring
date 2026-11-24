package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Settles several claims at once. Each selected claim is settled on its own, exactly as its Settle
 *  button would (one that goes to PENDING counts as settled), in list order (people in the order
 *  they were added, each person's claims newest first); one that cannot be settled is refused and
 *  left as it is (its own change rolls back and records nothing), and the rest go on. */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled and how many refused. */
    public record Result(int settled, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;

    public BulkSettleService(ClaimService claimService, RoleService roles) {
        this.claimService = claimService;
        this.roles = roles;
    }

    /** Not one transaction: each claim is settled in its own (see ClaimService.changeStatus). */
    public Result settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> wanted = new HashSet<>(ids);
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return new Result(0, wanted.size());
        }
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId).thenComparing(Claim::getListOrder, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Claim::getId, Comparator.reverseOrder()))
                .toList();
        int settled = 0;
        List<Long> batch = new java.util.ArrayList<>();
        for (Claim c : selected) {
            try {
                claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.SETTLED);
                settled++;
                batch.add(c.getId());
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // The claims it settled (PENDING counts) make the sheet's next batch, if there are any.
        claimService.markSettleBatch(sheetId, user, batch);
        // A selected id that is not a claim of this sheet is refused too.
        return new Result(settled, wanted.size() - settled);
    }
}
