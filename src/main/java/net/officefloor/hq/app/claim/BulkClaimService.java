package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    public BulkClaimService(ClaimService service, ClaimRepository claims, PersonRepository people) {
        this.service = service;
        this.claims = claims;
        this.people = people;
    }

    /**
     * Open each of the claims that can be opened, in list order (the order of people, newest claim
     * first within a person), so they are numbered in that order; any other is left as it is.
     */
    public Result open(String sheetId, Collection<Long> ids, String user) {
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
        int opened = 0;
        for (Claim c : ordered) {
            try {
                service.changeStatus(sheetId, c.getId(), ClaimStatus.OPEN, user);
                opened++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new Result(opened, refused);
    }
}
