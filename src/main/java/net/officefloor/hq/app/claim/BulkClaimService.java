package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Status changes to many claims at once. Each claim is changed in its own transaction, through
 * {@link ClaimService}, so one that is refused changes (and audits) nothing while the others go through.
 */
@Service
public class BulkClaimService {

    /** How many claims a bulk action changed and how many it refused. */
    public record Result(int done, int refused) {
    }

    private final ClaimService service;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final AccessService access;

    public BulkClaimService(ClaimService service, ClaimRepository claims, PersonRepository people, AccessService access) {
        this.access = access;
        this.service = service;
        this.claims = claims;
        this.people = people;
    }

    /**
     * Open each of the claims that can be opened, in list order (the order of people, newest claim
     * first within a person), so they are numbered in that order; any other is left as it is.
     */
    public Result open(String sheetId, Collection<Long> ids, String user) {
        return each(sheetId, ids, ClaimStatus.OPEN, user);
    }

    /**
     * Settle each of the claims, in list order, by exactly the rules of settling one claim: one that
     * goes to PENDING counts as settled; one that cannot be settled is left as it is and refused.
     */
    public Result settle(String sheetId, Collection<Long> ids, String user) {
        // The first claim settled numbers the batch; the rest of the claims settled by it share the number.
        Long[] batch = { null };
        return each(sheetId, ids, user, c -> batch[0] = service.settleInBatch(sheetId, c.getId(), user, batch[0])
                .getSettleBatch());
    }

    /**
     * Move each of the claims to the person, in list order, by exactly the rules of moving one claim
     * (each in its own transaction, with its own CLAIM_REASSIGNED and rollup lines); one that cannot be
     * moved is left as it is and refused.
     */
    public Result reassign(String sheetId, Collection<Long> ids, Long toPersonId, String user) {
        return each(sheetId, ids, user, c -> service.reassign(sheetId, c.getId(), toPersonId, user, true));
    }

    /** Move each claim to {@code next} in list order, each in its own transaction. */
    private Result each(String sheetId, Collection<Long> ids, ClaimStatus next, String user) {
        return each(sheetId, ids, user, c -> service.changeStatus(sheetId, c.getId(), next, user));
    }

    /** Apply the action to each claim in list order; one it refuses (or that is not on the sheet) is counted refused. */
    private Result each(String sheetId, Collection<Long> ids, String user, Consumer<Claim> action) {
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused, and the action itself goes through.
            return new Result(0, (int) ids.stream().distinct().count());
        }
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> all = people.findBySheetIdOrderByIdAsc(sheetId);
        for (int i = 0; i < all.size(); i++) {
            personOrder.put(all.get(i).getId(), i);
        }
        List<Claim> selected = ids.stream().distinct()
                .map(id -> claims.findByIdAndSheetId(id, sheetId).orElse(null))
                .toList();
        int refused = (int) selected.stream().filter(c -> c == null).count();
        List<Claim> ordered = selected.stream().filter(c -> c != null)
                .sorted(Comparator.<Claim>comparingInt(c -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                        .thenComparing(Claim::getListSeq, Comparator.reverseOrder()))
                .toList();
        int done = 0;
        for (Claim c : ordered) {
            try {
                action.accept(c);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new Result(done, refused);
    }
}
