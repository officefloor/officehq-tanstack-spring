package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Settles a selection of claims together, all or nothing. The claims are settled in list order
 * (people in the order the sheet lists them, newest claim first within a person), by exactly the
 * rules of settling one claim, in one transaction. A claim a clerk's settle makes PENDING counts as
 * settled; if any one cannot be settled (not OPEN, deferred, opened by the same user, dated in a
 * closed period, or not on the sheet) none of them is: every one counts as refused and nothing is
 * written.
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

    @Transactional
    public Result settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        List<Long> ordered = bulkOpen.inListOrder(sheetId, selected);
        if (ordered.size() != selected.size()) {
            // a selected id not on this sheet is refused, so none is settled
            return new Result(0, selected.size());
        }
        List<Long> settledIds = new ArrayList<>();
        for (Long id : ordered) {
            try {
                claimService.changeStatus(sheetId, user, id, ClaimStatus.SETTLED);
                settledIds.add(id);
            } catch (ClaimStatusChangeException | SelfSettleException | ClosedPeriodException
                     | ClaimNotFoundException | PersonNotFoundException | DeferException
                     | ProofRequiredException | net.officefloor.hq.app.role.PermissionDeniedException e) {
                // one refusal refuses them all: undo every settle made so far (their audit lines too)
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return new Result(0, selected.size());
            }
        }
        // a bulk settle that settled its claims is the sheet's next batch
        claimService.markSettleBatch(sheetId, user, settledIds);
        return new Result(settledIds.size(), 0);
    }
}
