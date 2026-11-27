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

    public ClaimBulkService(ClaimService service, ClaimRepository claims, PersonRepository people) {
        this.service = service;
        this.claims = claims;
        this.people = people;
    }

    /**
     * Open each selected claim that can be opened, in list order (the order of people, newest claim
     * first within a person), so their numbers follow that order; each that cannot is left as it is.
     */
    public Result open(String sheetId, Collection<Long> ids, String by) {
        Set<Long> selected = new LinkedHashSet<>(ids);
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> all = people.findBySheetIdOrderByIdAsc(sheetId);
        for (int i = 0; i < all.size(); i++) {
            personOrder.put(all.get(i).getId(), i);
        }
        List<Claim> chosen = new ArrayList<>(claims.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        chosen.sort(Comparator.<Claim>comparingInt(c -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                .thenComparing(Claim::getId, Comparator.reverseOrder()));
        int opened = 0;
        for (Claim c : chosen) {
            try {
                service.changeStatus(sheetId, c.getId(), ClaimStatus.OPEN, by);
                opened++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        // a selected id that is not a claim of this sheet is refused too
        return new Result(opened, selected.size() - opened);
    }
}
