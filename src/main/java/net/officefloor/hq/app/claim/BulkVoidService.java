package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.voidreason.VoidReasonException;
import org.springframework.stereotype.Service;

/**
 * Voids a selection of claims together, with one reason. Each is voided one at a time, in its own
 * transaction, in list order (people in the order the sheet lists them, newest claim first within a
 * person), by exactly the rules of voiding one claim (its CLAIM_VOIDED line and any rollup lines
 * included); a claim that cannot be voided (already VOID, SETTLED and not a steward's void, in a
 * closed period, without a reason while the sheet has void reasons, or not on the sheet) is left as
 * it is and counted as refused.
 */
@Service
public class BulkVoidService {

    /** How many of the selected claims were voided, and how many refused. */
    public record Result(int voided, int refused) {}

    private final ClaimService claimService;
    private final BulkOpenService bulkOpen;
    private final RoleService roles;

    public BulkVoidService(ClaimService claimService, BulkOpenService bulkOpen, RoleService roles) {
        this.claimService = claimService;
        this.bulkOpen = bulkOpen;
        this.roles = roles;
    }

    /** Voids the selected claims with {@code reason} (null: none). */
    public Result voidSelected(String sheetId, String user, Collection<Long> ids, String reason) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        List<Long> ordered = bulkOpen.inListOrder(sheetId, selected);
        int voided = 0;
        int refused = selected.size() - ordered.size(); // selected ids not on this sheet
        for (Long id : ordered) {
            try {
                claimService.changeStatus(sheetId, user, id, ClaimStatus.VOID, reason);
                voided++;
            } catch (ClaimStatusChangeException | ApprovalException | ClosedPeriodException | ClaimNotFoundException
                     | PersonNotFoundException | PermissionDeniedException | VoidReasonException e) {
                refused++;
            }
        }
        return new Result(voided, refused);
    }
}
