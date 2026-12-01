package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.ViewerGuard;
import org.springframework.stereotype.Service;

/**
 * Actions on many selected people at once. Each person is changed in its own transaction (through
 * {@link PersonService}), exactly as their own form would change them, so one that is refused
 * writes nothing and leaves the others to go through.
 */
@Service
public class PersonBulkService {

    /** How many of the selected people were changed and how many were refused. */
    public record BulkGradeResult(int changed, int refused) {
    }

    private final PersonService service;
    private final PersonRepository people;
    private final ViewerGuard viewers;

    public PersonBulkService(PersonService service, PersonRepository people, ViewerGuard viewers) {
        this.service = service;
        this.people = people;
        this.viewers = viewers;
    }

    /**
     * Gives each selected person, in list order, the grade from a date (null: the sheet's today), as
     * saving their editor with only the grade and its from-date changed would. A person who cannot
     * be changed is left as they are and counted as refused, as is a selected id that is not one of
     * the sheet's people. An archived sheet refuses the whole action; for a viewer every person is
     * refused (none changed, nothing written).
     */
    public BulkGradeResult grade(String sheetId, String user, Collection<Long> ids, String grade, LocalDate from) {
        viewers.requireNotArchived(sheetId);
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        int changed = 0;
        int refused = selected.size() - ordered.size();
        for (Person person : ordered) {
            try {
                // as an editor opened now would: the person as stored, at their latest version
                Person current = people.findByIdAndSheetId(person.getId(), sheetId).orElseThrow(
                        () -> new PersonNotFoundException(sheetId, person.getId()));
                service.update(sheetId, user, current.getId(), current.getVersion(), current.getName(), grade, from,
                        current.getTerms(),
                        current.getContact());
                changed++;
            } catch (RuntimeException e) {
                // refused: its transaction wrote nothing
                refused++;
            }
        }
        return new BulkGradeResult(changed, refused);
    }

    /** How many of the selected people were retired and how many were refused. */
    public record BulkRetireResult(int retired, int refused) {
    }

    /**
     * Retires each selected person, in list order, from a date (null: the sheet's today), exactly as
     * the row's retire does. A person who cannot be retired is left as they are and counted as
     * refused, as is a selected id that is not one of the sheet's people. An archived sheet refuses
     * the whole action; for a viewer every person is refused (none retired, nothing written).
     */
    public BulkRetireResult retire(String sheetId, String user, Collection<Long> ids, LocalDate from) {
        viewers.requireNotArchived(sheetId);
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        int retired = 0;
        int refused = selected.size() - ordered.size();
        for (Person person : ordered) {
            try {
                service.retire(sheetId, user, person.getId(), from);
                retired++;
            } catch (RuntimeException e) {
                // refused: its transaction wrote nothing
                refused++;
            }
        }
        return new BulkRetireResult(retired, refused);
    }

    /** How many of the selected people were held and how many were refused. */
    public record BulkHoldResult(int held, int refused) {
    }

    /**
     * Holds each selected person, in list order, from a date (null: the sheet's today) to an optional
     * to-date (null: open-ended), exactly as the row's hold does. A person who cannot be held is left as
     * they are and counted as refused, as is a selected id that is not one of the sheet's people. An
     * archived sheet refuses the whole action; for a viewer every person is refused (none held, nothing
     * written).
     */
    public BulkHoldResult hold(String sheetId, String user, Collection<Long> ids, LocalDate from, LocalDate to) {
        viewers.requireNotArchived(sheetId);
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        int held = 0;
        int refused = selected.size() - ordered.size();
        for (Person person : ordered) {
            try {
                service.hold(sheetId, user, person.getId(), from, to);
                held++;
            } catch (RuntimeException e) {
                // refused: its transaction wrote nothing
                refused++;
            }
        }
        return new BulkHoldResult(held, refused);
    }
}
