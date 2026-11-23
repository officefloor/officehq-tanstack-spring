package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Retires many people at once. Each selected person, in list order, is retired exactly as the
 * row's Retire would retire them, each in its own transaction through {@link PersonService#retire},
 * so each writes the same PERSON_RETIRED and rollup lines; a person whose retirement is refused is
 * left as they are.
 */
@Service
public class BulkRetireService {

    /** How many of the selected people were retired. */
    public record Result(int retired) {
    }

    private final PersonService people;

    public BulkRetireService(PersonService people) {
        this.people = people;
    }

    /** Not one transaction: every person is retired (or refused) in its own. */
    public Result retire(String sheetId, String user, Collection<Long> ids, LocalDate from) {
        Set<Long> selected = new HashSet<>(ids);
        int retired = 0;
        for (Person p : people.list(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                people.retire(sheetId, user, p.getId(), from);
                retired++;
            } catch (ResponseStatusException e) {
                // refused: this person is left as they are
            }
        }
        return new Result(retired);
    }
}
