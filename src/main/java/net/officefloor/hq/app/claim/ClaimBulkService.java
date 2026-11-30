package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Actions on many selected claims at once. Each claim is changed in its own transaction (through
 * {@link ClaimService}), so one that is refused writes nothing and leaves the others to go through.
 */
@Service
public class ClaimBulkService {

    /** How many of the selected claims were opened and how many were refused. */
    public record BulkResult(int opened, int refused) {
    }

    private final ClaimService claims;
    private final PersonRepository people;
    private final SheetService sheets;

    public ClaimBulkService(ClaimService claims, PersonRepository people, SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
    }

    /** How many of the selected claims were settled (or made PENDING) and how many were refused. */
    /** `batch` the number of the batch it made, null when it settled none. */
    public record BulkSettleResult(int settled, int refused, Integer batch) {
    }

    /**
     * Open the selected claims in list order (the people in their list order, newest claim first
     * within a person), each numbered as it opens; a claim that cannot be opened is left as it is
     * and counted as refused, as is a selected id that is not one of the sheet's claims.
     */
    public BulkResult open(String sheetId, String user, Collection<Long> ids) {
        int[] done = apply(sheetId, user, ids, ClaimStatus.OPEN);
        return new BulkResult(done[0], done[1]);
    }

    /**
     * Settle the selected claims in list order, each by the rules of settling one claim: a claim
     * that goes to PENDING (a clerk's settle above the clerk limit) counts as settled; a claim that
     * cannot be settled is left as it is and counted as refused, as is a selected id that is not one
     * of the sheet's claims.
     */
    public BulkSettleResult settle(String sheetId, String user, Collection<Long> ids) {
        int batch = sheets.nextSettleBatch(sheetId);
        int[] done = apply(sheetId, user, ids,
                id -> claims.changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null, batch));
        return new BulkSettleResult(done[0], done[1], done[0] > 0 ? batch : null);
    }

    /** How many of the selected claims were moved to another person and how many were refused. */
    public record BulkReassignResult(int reassigned, int refused) {
    }

    /**
     * Move the selected claims to the person in list order, each by the rules of moving one claim
     * (each with its own CLAIM_REASSIGNED and rollup lines); a claim that cannot be moved is left as it
     * is and counted as refused, as is a selected id that is not one of the sheet's claims.
     */
    public BulkReassignResult reassign(String sheetId, String user, Collection<Long> ids, Long toPersonId) {
        int[] done = apply(sheetId, user, ids, id -> claims.reassign(sheetId, user, id, toPersonId, true));
        return new BulkReassignResult(done[0], done[1]);
    }

    /** Change each selected claim's status in list order: how many went through and how many were refused. */
    private int[] apply(String sheetId, String user, Collection<Long> ids, ClaimStatus next) {
        return apply(sheetId, user, ids, id -> claims.changeStatus(sheetId, user, id, next));
    }

    /** Apply the change to each selected claim in list order: how many went through and how many were refused. */
    private int[] apply(String sheetId, String user, Collection<Long> ids, Consumer<Long> change) {
        Set<Long> selected = Set.copyOf(ids);
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.findBySheetIdOrderByIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        List<Claim> ordered = new ArrayList<>(claims.list(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        // a stable sort by person keeps each person's claims in their list order (newest listed first,
        // so a claim moved to them comes before the claims they already had)
        ordered.sort(Comparator
                .comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)));
        int passed = 0;
        int refused = selected.size() - ordered.size();
        for (Claim claim : ordered) {
            try {
                change.accept(claim.getId());
                passed++;
            } catch (RuntimeException e) {
                // refused (wrong status, dated in a closed period, self-settle, ...): its transaction wrote nothing
                refused++;
            }
        }
        return new int[] {passed, refused};
    }
}
