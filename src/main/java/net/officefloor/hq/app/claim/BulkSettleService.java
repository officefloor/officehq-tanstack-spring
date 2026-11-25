package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;

/**
 * Settles a selection of claims together. Each is settled one at a time, in its own transaction, in
 * list order (people in the order the sheet lists them, newest claim first within a person), by
 * exactly the rules of settling one claim. A claim a clerk's settle makes PENDING counts as settled;
 * a claim that cannot be settled (not OPEN, deferred, opened by the same user, dated in a closed period, or not
 * on the sheet) is left as it is and counted as refused.
 */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled, and how many refused. */
    public record Result(int settled, int refused) {}

    private final ClaimService claimService;
    private final BulkOpenService bulkOpen;
    private final RoleService roles;

    public BulkSettleService(ClaimService claimService, BulkOpenService bulkOpen, RoleService roles) {
        this.roles = roles;
        this.claimService = claimService;
        this.bulkOpen = bulkOpen;
    }

    public Result settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        List<Long> ordered = bulkOpen.inListOrder(sheetId, selected);
        List<Long> settledIds = new ArrayList<>();
        int refused = selected.size() - ordered.size(); // selected ids not on this sheet
        for (Long id : ordered) {
            try {
                claimService.changeStatus(sheetId, user, id, ClaimStatus.SETTLED);
                settledIds.add(id);
            } catch (ClaimStatusChangeException | SelfSettleException | ClosedPeriodException
                     | ClaimNotFoundException | PersonNotFoundException | DeferException
                     | ProofRequiredException | net.officefloor.hq.app.role.PermissionDeniedException e) {
                refused++;
            }
        }
        // a bulk settle that settled at least one claim is the sheet's next batch
        claimService.markSettleBatch(sheetId, settledIds);
        return new Result(settledIds.size(), refused);
    }
}
