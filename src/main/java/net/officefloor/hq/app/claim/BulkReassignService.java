package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;

/**
 * Moves a selection of claims to one person together. Each is moved one at a time, in its own
 * transaction, in list order (people in the order the sheet lists them, newest claim first within a
 * person), by the rules of moving one claim; a claim that cannot be moved (not a steward's move, not
 * DRAFT, OPEN or PENDING, dated in a closed period, after the person's retirement, or not on the
 * sheet) is left as it is and counted as refused.
 */
@Service
public class BulkReassignService {

    /** How many of the selected claims were moved, and how many refused. */
    public record Result(int reassigned, int refused) {}

    private final ClaimService claimService;
    private final BulkOpenService bulkOpen;
    private final RoleService roles;

    public BulkReassignService(ClaimService claimService, BulkOpenService bulkOpen, RoleService roles) {
        this.claimService = claimService;
        this.bulkOpen = bulkOpen;
        this.roles = roles;
    }

    public Result reassign(String sheetId, String user, Collection<Long> ids, Long toPersonId) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        List<Long> ordered = bulkOpen.inListOrder(sheetId, selected);
        int reassigned = 0;
        int refused = selected.size() - ordered.size(); // selected ids not on this sheet
        for (Long id : ordered) {
            try {
                claimService.reassign(sheetId, user, id, toPersonId, true);
                reassigned++;
            } catch (ReassignException | ClosedPeriodException | ClaimNotFoundException
                     | PersonNotFoundException | PermissionDeniedException e) {
                refused++;
            }
        }
        return new Result(reassigned, refused);
    }
}
