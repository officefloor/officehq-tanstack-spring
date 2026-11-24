package net.officefloor.hq.app.claim;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Re-dates several claims at once. Each selected claim is re-dated on its own, as its Re-date button
 *  would (who may, which statuses, closed periods, retirement, with the same CLAIM_REDATED and rollup
 *  records), in list order (people in the order they were added, each person's claims newest first);
 *  one that cannot be re-dated is refused and left as it is (its own change rolls back and records
 *  nothing), and the rest go on. */
@Service
public class BulkRedateService {

    /** How many of the selected claims were re-dated and how many refused. */
    public record Result(int redated, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;

    public BulkRedateService(ClaimService claimService, RoleService roles) {
        this.claimService = claimService;
        this.roles = roles;
    }

    /** Not one transaction: each claim is re-dated in its own (see ClaimService.redate). */
    public Result redate(String sheetId, String user, Collection<Long> ids, LocalDate date) {
        Set<Long> wanted = new HashSet<>(ids);
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return new Result(0, wanted.size());
        }
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(claimService.listOrder(sheetId))
                .toList();
        int redated = 0;
        for (Claim c : selected) {
            try {
                claimService.redate(sheetId, user, c.getId(), date);
                redated++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // A selected id that is not a claim of this sheet is refused too.
        return new Result(redated, wanted.size() - redated);
    }
}
