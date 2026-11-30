package net.officefloor.hq.app.person;

import net.officefloor.hq.app.access.ViewerGuard;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final SheetRepository sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final SheetService sheetService;

    private final ViewerGuard viewers;

    public PersonService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches, SheetRepository sheets, Audit audit, RollupService rollup,
            SheetService sheetService, ViewerGuard viewers) {
        this.viewers = viewers;
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.sheetService = sheetService;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's people, in the order they were added. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        requireSheet(sheetId);
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms) {
        viewers.requireEditor(sheetId, user);
        requireSheet(sheetId);
        requireNameFree(sheetId, name, null);
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person fresh = new Person(sheetId, name, grade);
        fresh.setTerms(terms);
        Person person = people.saveAndFlush(fresh);
        if (terms == null) {
            audit.change("PERSON_ADDED", sheetId, user, "name=" + person.getName(), "grade=" + grade);
        } else {
            audit.change("PERSON_ADDED", sheetId, user, "name=" + person.getName(), "grade=" + grade,
                    "terms=" + terms);
        }
        rollup.record(sheetId, user, before);
        return person;
    }

    /**
     * Saves a person's editor. `version` is the version of the person the editor loaded: when
     * someone else has saved the person since, the save is refused and nothing is stored. The grade
     * is recorded from `gradeFrom` (null: the sheet's today), keeping the grades already recorded —
     * except that a save leaving the grade in force today as it is, with no from-date, records none.
     */
    @Transactional
    public Person update(String sheetId, String user, Long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (person.getVersion() != version) {
            throw new PersonChangedException(sheetId, id);
        }
        requireNameFree(sheetId, name, id);
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.setName(name);
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            person.setGradeFrom(gradeFrom == null ? today : gradeFrom, grade);
        }
        boolean termsChanged = !java.util.Objects.equals(terms, person.getTerms());
        person.setTerms(terms);
        people.flush();
        if (termsChanged) {
            audit.change("PERSON_EDITED", sheetId, user, "name=" + person.getName(), "grade=" + person.gradeOn(today),
                    "terms=" + (terms == null ? "" : terms.toString()));
        } else {
            audit.change("PERSON_EDITED", sheetId, user, "name=" + person.getName(), "grade=" + person.gradeOn(today));
        }
        rollup.record(sheetId, user, before);
        return person;
    }

    /** Retires the person from a date; a missing date takes the sheet's today. Once the sheet's today
     *  reaches it, their OPEN and PENDING claims not bound by a statement count in no live total. */
    @Transactional
    public Person retire(String sheetId, String user, Long id, LocalDate from) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.retire(from == null ? today : from);
        people.flush();
        audit.change("PERSON_RETIRED", sheetId, user, "name=" + person.getName(),
                "from=" + person.getRetiredFrom());
        // from the day their retirement date is reached, their OPEN and PENDING claims (unbound) leave the live totals
        rollup.record(sheetId, user, before);
        return person;
    }

    /**
     * Puts the person on hold from a date (missing: the sheet's today) to an optional to-date. Their OPEN
     * and PENDING claims dated within the hold, and not bound by a statement, count in no live total.
     * Refused when the to-date is before the from-date.
     */
    @Transactional
    public Person hold(String sheetId, String user, Long id, LocalDate from, LocalDate to) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        LocalDate start = from == null ? today : from;
        if (to != null && to.isBefore(start)) {
            throw new InvalidHoldException("A hold's to-date may not be before its from-date.");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.addHold(start, to);
        people.flush();
        audit.change("PERSON_HELD", sheetId, user, "name=" + person.getName(), "from=" + start);
        rollup.record(sheetId, user, before);
        return person;
    }

    /** Each person's patrons on the sheet (person id to patron ids, in the order they were named). */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> patrons(String sheetId) {
        Map<Long, List<Long>> byPerson = new HashMap<>();
        for (PersonPatron link : patrons.findBySheetId(sheetId)) {
            byPerson.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(link.getPatronId());
        }
        return byPerson;
    }

    /** Names another person on the sheet as the person's patron; refused for themselves or a patron already named. */
    @Transactional
    public Person addPatron(String sheetId, String user, Long id, Long patronId) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, patronId));
        if (person.getId().equals(patron.getId())) {
            throw new InvalidPatronException(person.getName() + " cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new InvalidPatronException(patron.getName() + " is already a patron of " + person.getName());
        }
        patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        audit.change("PATRON_ADDED", sheetId, user, "name=" + person.getName(), "patron=" + patron.getName());
        return person;
    }

    /** Each person's watchers on the sheet (person id to user names, in the order they started watching). */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> watchers(String sheetId) {
        Map<Long, List<String>> byPerson = new HashMap<>();
        for (PersonWatch w : watches.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(w.getPersonId(), k -> new ArrayList<>()).add(w.getUser());
        }
        return byPerson;
    }

    /** The users watching the person, in the order they started watching. */
    @Transactional(readOnly = true)
    public List<String> watchersOf(Long personId) {
        return watches.findByPersonIdOrderByIdAsc(personId).stream().map(PersonWatch::getUser).toList();
    }

    /** Toggles whether the user watches the person: starts watching when not, else stops. */
    @Transactional
    public Person toggleWatch(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        var existing = watches.findByPersonIdAndUser(person.getId(), by);
        if (existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.change("PERSON_UNWATCHED", sheetId, by, "name=" + person.getName());
        } else {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), by));
            audit.change("PERSON_WATCHED", sheetId, by, "name=" + person.getName());
        }
        return person;
    }

    /** Refuses a name already used on the sheet by anyone other than the person `self`. */
    private void requireNameFree(String sheetId, String name, Long self) {
        people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new DuplicatePersonNameException(sheetId, name.trim());
                });
    }

    private void requireSheet(String sheetId) {
        if (!sheets.existsById(sheetId)) {
            throw new SheetNotFoundException(sheetId);
        }
    }
}
