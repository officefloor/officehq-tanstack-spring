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
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Moves a selection of claims to one person together, each by exactly the rules of moving one claim
 * (its own CLAIM_REASSIGNED and rollup lines), in list order: people in the order they were added,
 * each person's claims newest first. A claim that cannot be moved is left as it is and counted as refused.
 */
@Service
public class BulkReassignService {

    /** How many of the selected claims were moved and how many refused. */
    public record Result(int reassigned, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;

    public BulkReassignService(ClaimService claims, PersonService people, RollupService rollup,
            SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    public Result reassign(String sheet, String user, Collection<Long> ids, Long toPersonId) {
        Set<Long> selected = new HashSet<>(ids);
        if (sheets.archived(sheet)) {
            return new Result(0, selected.size()); // nothing changes on an archived sheet
        }
        HashMap<Long, Integer> personOrder = new HashMap<>();
        List<Person> list = people.list(sheet);
        for (int i = 0; i < list.size(); i++) {
            personOrder.put(list.get(i).getId(), i);
        }
        // the sheet's claims come newest first; keep that order within each person
        List<Claim> chosen = new ArrayList<>(claims.list(sheet).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        // a stable sort by person keeps the list order (newest first, a moved claim newest) within each person
        chosen.sort(Comparator.comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)));
        int done = 0;
        for (Claim c : chosen) {
            try {
                rollup.change(sheet, user,
                        () -> claims.reassign(sheet, user, c.getPersonId(), c.getId(), toPersonId, true));
                done++;
            } catch (RuntimeException refused) {
                // left as it is
            }
        }
        return new Result(done, selected.size() - done);
    }
}
