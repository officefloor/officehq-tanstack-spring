package net.officefloor.hq.app.bulk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;

/**
 * Moves a selection of claims to a status, each as its own change (its own audit lines and
 * figures), in list order: people in the order they were added, each person's claims newest first.
 * A claim that cannot be moved is left as it is.
 */
final class BulkClaims {

    private BulkClaims() {
    }

    /** @return how many of the selected claims went through. */
    static int apply(ClaimService claims, PersonService people, RollupService rollup, String sheet, String user,
            Collection<Long> ids, ClaimStatus next) {
        return apply(claims, people, rollup, sheet, user, ids, next, c -> {
        });
    }

    /**
     * As {@link #apply(ClaimService, PersonService, RollupService, String, String, Collection, ClaimStatus)},
     * running {@code done} on each claim that went through, within its change.
     */
    static int apply(ClaimService claims, PersonService people, RollupService rollup, String sheet, String user,
            Collection<Long> ids, ClaimStatus next, Consumer<Claim> done) {
        int count = 0;
        for (Claim c : ordered(claims, people, sheet, ids)) {
            try {
                rollup.change(sheet, user, () -> {
                    Claim moved = claims.changeStatus(sheet, user, c.getPersonId(), c.getId(), next);
                    done.accept(moved);
                    return moved;
                });
                count++;
            } catch (RuntimeException refused) {
                // left as it is
            }
        }
        return count;
    }

    /** The selected claims of the sheet in list order: people in the order they were added, each person's claims newest first. */
    static List<Claim> ordered(ClaimService claims, PersonService people, String sheet, Collection<Long> ids) {
        Set<Long> selected = new HashSet<>(ids);
        HashMap<Long, Integer> personOrder = new HashMap<>();
        List<Person> list = people.list(sheet);
        for (int i = 0; i < list.size(); i++) {
            personOrder.put(list.get(i).getId(), i);
        }
        // the sheet's claims come newest first; keep that order within each person
        List<Claim> chosen = new ArrayList<>(claims.list(sheet).stream().filter(c -> selected.contains(c.getId()))
                .toList());
        // a stable sort by person keeps the list order (newest first, a moved claim newest) within each person
        chosen.sort(Comparator.comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)));
        return chosen;
    }
}
