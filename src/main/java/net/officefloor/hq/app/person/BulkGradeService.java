package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Gives many people a grade at once. Each selected person, in list order, is given the grade from the
 * date exactly as saving the person form would ({@link PersonService#update}), each in its own
 * transaction, with the same PERSON_EDITED and rollup lines; one that is refused changes nothing. A
 * user who may change nothing on the sheet (a viewer, or any user of an archived sheet) has each refused.
 */
@Service
public class BulkGradeService {

    /** How many people were given the grade and how many were refused. */
    public record Result(int changed, int refused) {
    }

    private final PersonService service;
    private final PersonRepository people;
    private final AccessService access;

    public BulkGradeService(PersonService service, PersonRepository people, AccessService access) {
        this.service = service;
        this.people = people;
        this.access = access;
    }

    /** {@code from} null: the sheet's today, as the person form takes a blank from-date. */
    public Result grade(String sheetId, Collection<Long> ids, String grade, LocalDate from, String user) {
        Set<Long> wanted = new HashSet<>(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> wanted.contains(p.getId())).toList();
        int changed = 0;
        int refused = wanted.size() - ordered.size();
        for (Person p : ordered) {
            try {
                access.requireEditor(sheetId, user);
                service.update(sheetId, p.getId(), p.getName(), grade, from, p.getTerms(), p.getContact(), user, null);
                changed++;
            } catch (ResponseStatusException | org.springframework.dao.OptimisticLockingFailureException e) {
                refused++;
            }
        }
        return new Result(changed, refused);
    }
}
