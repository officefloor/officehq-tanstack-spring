package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Opens several claims at once. Each selected claim is opened on its own, as its Open button would,
 *  in list order (people in the order they were added, each person's claims newest first), so they
 *  are numbered in that order; one that cannot be opened is refused and left as it is (its own
 *  change rolls back and records nothing), and the rest go on. */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened and how many refused. */
    public record Result(int opened, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;

    public BulkOpenService(ClaimService claimService, RoleService roles) {
        this.claimService = claimService;
        this.roles = roles;
    }

    /** Not one transaction: each claim is opened in its own (see ClaimService.changeStatus). */
    public Result open(String sheetId, String user, Collection<Long> ids) {
        Set<Long> wanted = new HashSet<>(ids);
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return new Result(0, wanted.size());
        }
        // People are listed in the order they were added (by id).
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId).thenComparing(Claim::getListOrder, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Claim::getId, Comparator.reverseOrder()))
                .toList();
        int opened = 0;
        for (Claim c : selected) {
            try {
                claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.OPEN);
                opened++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // A selected id that is not a claim of this sheet is refused too.
        return new Result(opened, wanted.size() - opened);
    }
}
