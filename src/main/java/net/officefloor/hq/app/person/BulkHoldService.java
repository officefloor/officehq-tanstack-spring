package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Holds many people at once. Each selected person, in list order, is held exactly as the row's
 * Hold would hold them, each in its own transaction through {@link PersonService#hold}, so each
 * writes the same PERSON_HELD and rollup lines; a person whose hold is refused is left as they are.
 */
@Service
public class BulkHoldService {

    /** How many of the selected people were held. */
    public record Result(int held) {
    }

    private final PersonService people;

    public BulkHoldService(PersonService people) {
        this.people = people;
    }

    /** Not one transaction: every person is held (or refused) in its own. */
    public Result hold(String sheetId, String user, Collection<Long> ids, LocalDate from, LocalDate to) {
        Set<Long> selected = new HashSet<>(ids);
        int held = 0;
        for (Person p : people.list(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                people.hold(sheetId, user, p.getId(), from, to);
                held++;
            } catch (ResponseStatusException e) {
                // refused: this person is left as they are
            }
        }
        return new Result(held);
    }
}
