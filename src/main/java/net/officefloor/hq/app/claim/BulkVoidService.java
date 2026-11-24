package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Voids several claims at once. Each selected claim is voided on its own, exactly as its Void button
 *  would (who may, which statuses, closed periods, the reason rule, with the same CLAIM_VOIDED and
 *  rollup records), in list order (people in the order they were added, each person's claims newest
 *  first); one that cannot be voided is refused and left as it is (its own change rolls back and
 *  records nothing), and the rest go on. */
@Service
public class BulkVoidService {

    /** How many of the selected claims were voided and how many refused. */
    public record Result(int voided, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;

    public BulkVoidService(ClaimService claimService, RoleService roles) {
        this.claimService = claimService;
        this.roles = roles;
    }

    /** Not one transaction: each claim is voided in its own (see ClaimService.changeStatus). */
    public Result voidAll(String sheetId, String user, Collection<Long> ids, String reason) {
        Set<Long> wanted = new HashSet<>(ids);
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return new Result(0, wanted.size());
        }
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(claimService.listOrder(sheetId))
                .toList();
        int voided = 0;
        for (Claim c : selected) {
            try {
                claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.VOID, reason);
                voided++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // A selected id that is not a claim of this sheet is refused too.
        return new Result(voided, wanted.size() - voided);
    }
}
