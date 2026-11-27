package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Actions on many selected claims at once. Each claim is acted on in its own transaction (through
 * {@link ClaimService}), so one that is refused changes nothing and leaves the others to go ahead.
 */
@Service
public class ClaimBulkService {

    /** How many of the selected claims were acted on, and how many were refused. */
    public record Result(int done, int refused) {
    }

    private final ClaimService service;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RoleService roles;
    private final SheetService sheets;

    public ClaimBulkService(ClaimService service, ClaimRepository claims, PersonRepository people, RoleService roles,
            SheetService sheets) {
        this.sheets = sheets;
        this.service = service;
        this.claims = claims;
        this.people = people;
        this.roles = roles;
    }

    /**
     * Open each selected claim that can be opened, in list order (the order of people, newest claim
     * first within a person), so their numbers follow that order; each that cannot is left as it is.
     */
    public Result open(String sheetId, Collection<Long> ids, String by) {
        return each(sheetId, ids, by, ClaimStatus.OPEN);
    }

    /**
     * Settle each selected claim by exactly the rules of settling one claim, in list order; a claim
     * that goes to PENDING counts as settled, each that cannot be settled is left as it is.
     */
    public Result settle(String sheetId, Collection<Long> ids, String by) {
        return each(sheetId, ids, by, ClaimStatus.SETTLED);
    }

    /**
     * Move each selected claim to another person by exactly the rules of moving one claim, in list
     * order (as listed when the action starts); each that cannot be moved is left as it is.
     */
    public Result reassign(String sheetId, Collection<Long> ids, Long toPersonId, String by) {
        Set<Long> selected = new LinkedHashSet<>(ids);
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return new Result(0, selected.size());
        }
        int done = 0;
        for (Claim c : inListOrder(sheetId, selected)) {
            try {
                service.reassign(sheetId, c.getId(), toPersonId, by, true);
                done++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(done, selected.size() - done);
    }

    private Map<Long, Integer> personOrder(String sheetId) {
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> all = people.findBySheetIdOrderByIdAsc(sheetId);
        for (int i = 0; i < all.size(); i++) {
            personOrder.put(all.get(i).getId(), i);
        }
        return personOrder;
    }

    /** Move each selected claim to a status, in list order; each that is refused is left as it is. */
    private Result each(String sheetId, Collection<Long> ids, String by, ClaimStatus to) {
        Set<Long> selected = new LinkedHashSet<>(ids);
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            // a viewer's (or an archived sheet's) bulk action goes through with nothing done: every selected claim is refused
            return new Result(0, selected.size());
        }
        int done = 0;
        List<Long> changed = new ArrayList<>();
        for (Claim c : inListOrder(sheetId, selected)) {
            try {
                service.changeStatus(sheetId, c.getId(), to, by);
                changed.add(c.getId());
                done++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        if (to == ClaimStatus.SETTLED) {
            // a bulk settle that settled at least one claim (PENDING counts) is a numbered batch
            service.markSettleBatch(sheetId, changed);
        }
        // a selected id that is not a claim of this sheet is refused too
        return new Result(done, selected.size() - done);
    }

    /**
     * The selected claims of the sheet in list order: people as added, each person's claims as they
     * are listed, newest first (a moved claim by its list rank).
     */
    private List<Claim> inListOrder(String sheetId, Set<Long> selected) {
        Map<Long, Integer> personOrder = personOrder(sheetId);
        List<Claim> chosen = new ArrayList<>(claims.findListedBySheetId(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        // a stable sort keeps each person's claims as listed
        chosen.sort(Comparator.comparingInt(c -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)));
        return chosen;
    }
}
