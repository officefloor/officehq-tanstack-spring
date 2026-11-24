package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Gives several people a grade at once. Each selected person, in list order (the order they were
 *  added), is given the grade from the from-date exactly as saving the person form would (name and
 *  terms kept as they are), each in its own change with its own PERSON_EDITED and rollup lines; one
 *  that is refused is left as it is and the rest go on. */
@Service
public class BulkGradeService {

    private final PersonService people;

    public BulkGradeService(PersonService people) {
        this.people = people;
    }

    /** Not one transaction: each person is saved in its own (see PersonService.update). Returns how
     *  many people were changed. */
    public int grade(String sheetId, String user, Collection<Long> ids, String grade, LocalDate from) {
        Set<Long> wanted = new HashSet<>(ids);
        List<Person> selected = people.list(sheetId, user).stream()
                .filter(p -> wanted.contains(p.getId()))
                .toList();
        int changed = 0;
        for (Person p : selected) {
            try {
                people.update(sheetId, user, p.getId(), p.getName(), grade, from, p.getTerms(), null);
                changed++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        return changed;
    }
}
