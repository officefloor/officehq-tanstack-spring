package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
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

    public ClaimBulkService(ClaimService claims, PersonRepository people) {
        this.claims = claims;
        this.people = people;
    }

    /**
     * Open the selected claims in list order (the people in their list order, newest claim first
     * within a person), each numbered as it opens; a claim that cannot be opened is left as it is
     * and counted as refused, as is a selected id that is not one of the sheet's claims.
     */
    public BulkResult open(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.findBySheetIdOrderByIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        List<Claim> ordered = new ArrayList<>(claims.list(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        ordered.sort(Comparator
                .comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                .thenComparing(Claim::getId, Comparator.reverseOrder()));
        int opened = 0;
        int refused = selected.size() - ordered.size();
        for (Claim claim : ordered) {
            try {
                claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.OPEN);
                opened++;
            } catch (RuntimeException e) {
                // refused (not a draft, dated in a closed period, ...): its transaction wrote nothing
                refused++;
            }
        }
        return new BulkResult(opened, refused);
    }
}
