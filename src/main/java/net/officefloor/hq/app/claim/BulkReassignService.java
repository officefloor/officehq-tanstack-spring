package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Moves several claims to another person at once. Each selected claim is moved on its own, as its
 *  Move button would (who may, which statuses, closed periods, retirement, with the same
 *  CLAIM_REASSIGNED and rollup records), in list order (people in the order they were added, each
 *  person's claims newest first); one that cannot be moved is refused and left as it is (its own
 *  change rolls back and records nothing), and the rest go on. */
@Service
public class BulkReassignService {

    /** How many of the selected claims were moved and how many refused. */
    public record Result(int reassigned, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;

    public BulkReassignService(ClaimService claimService, RoleService roles) {
        this.claimService = claimService;
        this.roles = roles;
    }

    /** Not one transaction: each claim is moved in its own (see ClaimService.reassign). */
    public Result reassign(String sheetId, String user, Collection<Long> ids, long toPersonId) {
        Set<Long> wanted = new HashSet<>(ids);
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return new Result(0, wanted.size());
        }
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId).thenComparing(Claim::getListOrder, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Claim::getId, Comparator.reverseOrder()))
                .toList();
        int moved = 0;
        for (Claim c : selected) {
            try {
                claimService.reassign(sheetId, user, c.getId(), toPersonId, true);
                moved++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // A selected id that is not a claim of this sheet is refused too.
        return new Result(moved, wanted.size() - moved);
    }
}
