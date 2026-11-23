package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Gives many people a grade at once. Each selected person, in list order, is saved exactly as the
 * person form would save them with that grade and from-date (their name and terms as they are),
 * each in its own transaction through {@link PersonService#update}, so each writes the same
 * PERSON_EDITED and rollup lines; a person whose save is refused is left as they are.
 */
@Service
public class BulkGradeService {

    /** How many of the selected people were changed. */
    public record Result(int changed) {
    }

    private final PersonService people;

    public BulkGradeService(PersonService people) {
        this.people = people;
    }

    /** Not one transaction: every person is saved (or refused) in its own. */
    public Result grade(String sheetId, String user, Collection<Long> ids, String grade, LocalDate from) {
        Set<Long> selected = new HashSet<>(ids);
        int changed = 0;
        for (Person p : people.list(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                people.update(sheetId, user, p.getId(), p.getVersion(), p.getName(), grade, from, p.getTerms(), p.getContact());
                changed++;
            } catch (ResponseStatusException e) {
                // refused: this person is left as they are
            }
        }
        return new Result(changed);
    }
}
