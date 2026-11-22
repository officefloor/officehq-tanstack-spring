package net.officefloor.hq.app.bulk;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;

/**
 * Gives a selection of people a grade together. Each person is changed exactly as the person form
 * would change them (keeping their name and terms), as its own change with its own audit lines and
 * figures, in list order: people in the order they were added. A person who cannot be changed is
 * left as they are and not counted.
 */
@Service
public class BulkGradeService {

    /** How many of the selected people were changed. */
    public record Result(int graded) {
    }

    private final PersonService people;
    private final RollupService rollup;

    public BulkGradeService(PersonService people, RollupService rollup) {
        this.people = people;
        this.rollup = rollup;
    }

    public Result grade(String sheet, String user, Grade grade, LocalDate from, Collection<Long> ids) {
        Set<Long> selected = new HashSet<>(ids);
        List<Long> chosen = people.list(sheet).stream().map(Person::getId).filter(selected::contains).toList();
        int done = 0;
        for (Long id : chosen) {
            try {
                rollup.change(sheet, user, () -> {
                    // the person as the store holds them now, as a freshly opened editor would
                    Person p = people.list(sheet).stream().filter(x -> x.getId().equals(id)).findFirst()
                            .orElseThrow();
                    return people.update(sheet, user, id, p.getVersion(), p.getName(), grade, from, p.getTerms());
                });
                done++;
            } catch (RuntimeException refused) {
                // left as they are
            }
        }
        return new Result(done);
    }
}
