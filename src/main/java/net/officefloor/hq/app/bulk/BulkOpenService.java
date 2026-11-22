package net.officefloor.hq.app.bulk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;

/**
 * Opens a selection of claims together. Each claim is opened as its own change (its own audit
 * lines and figures), in list order: people in the order they were added, each person's claims
 * newest first. A claim that cannot be opened is left as it is and counted as refused.
 */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened and how many refused. */
    public record Result(int opened, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;

    public BulkOpenService(ClaimService claims, PersonService people, RollupService rollup) {
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
    }

    public Result open(String sheet, String user, Collection<Long> ids) {
        Set<Long> selected = new HashSet<>(ids);
        HashMap<Long, Integer> personOrder = new HashMap<>();
        List<Person> list = people.list(sheet);
        for (int i = 0; i < list.size(); i++) {
            personOrder.put(list.get(i).getId(), i);
        }
        // the sheet's claims come newest first; keep that order within each person
        List<Claim> chosen = new ArrayList<>(claims.list(sheet).stream().filter(c -> selected.contains(c.getId()))
                .toList());
        chosen.sort(Comparator.comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                .thenComparing(Claim::getId, Comparator.reverseOrder()));
        int opened = 0;
        for (Claim c : chosen) {
            try {
                rollup.change(sheet, user,
                        () -> claims.changeStatus(sheet, user, c.getPersonId(), c.getId(), ClaimStatus.OPEN));
                opened++;
            } catch (RuntimeException refused) {
                // left as it is
            }
        }
        return new Result(opened, selected.size() - opened);
    }
}
