package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;

/**
 * Opens a selection of claims together. They are opened one at a time, each in its own
 * transaction, in list order: people in the order the sheet lists them, newest claim first within a
 * person; so they are numbered in that order. A claim that cannot be opened (not a DRAFT, dated in a
 * closed period, not on the sheet, needing a note it lacks, or over its period's claim cap) is left as it is and counted as refused.
 * One that goes to REVIEW (its due above the review threshold on its date) counts as opened.
 */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened, and how many refused. */
    public record Result(int opened, int refused) {}

    private final ClaimService claimService;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RoleService roles;

    public BulkOpenService(ClaimService claimService, ClaimRepository claims, PersonRepository people,
                           RoleService roles) {
        this.roles = roles;
        this.claimService = claimService;
        this.claims = claims;
        this.people = people;
    }

    public Result open(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        List<Long> ordered = inListOrder(sheetId, selected);
        int opened = 0;
        int refused = selected.size() - ordered.size(); // selected ids not on this sheet
        for (Long id : ordered) {
            try {
                claimService.changeStatus(sheetId, user, id, ClaimStatus.OPEN);
                opened++;
            } catch (ClaimStatusChangeException | ClosedPeriodException | ClaimNotFoundException | NoteRequiredException | ClaimCapException | net.officefloor.hq.app.role.PermissionDeniedException e) {
                refused++;
            }
        }
        return new Result(opened, refused);
    }

    /**
     * The selected claims that are on the sheet, in list order: people in the order the sheet lists
     * them, newest claim first within a person.
     */
    List<Long> inListOrder(String sheetId, Set<Long> selected) {
        Map<Long, Integer> personOrder = new HashMap<>();
        var listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        List<Long> ordered = claimService.list(sheetId).stream() // newest first
                .filter(c -> selected.contains(c.getId()))
                .sorted((a, b) -> Integer.compare(
                        personOrder.getOrDefault(a.getPersonId(), Integer.MAX_VALUE),
                        personOrder.getOrDefault(b.getPersonId(), Integer.MAX_VALUE)))
                .map(Claim::getId)
                .toList();
        return ordered;
    }
}
