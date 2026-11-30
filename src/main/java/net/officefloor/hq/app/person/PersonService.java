package net.officefloor.hq.app.person;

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
    private final SheetRepository sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final SheetService sheetService;

    public PersonService(PersonRepository people, PersonPatronRepository patrons, SheetRepository sheets, Audit audit, RollupService rollup,
            SheetService sheetService) {
        this.people = people;
        this.patrons = patrons;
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
    public Person add(String sheetId, String user, String name, String grade) {
        requireSheet(sheetId);
        requireNameFree(sheetId, name, null);
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.saveAndFlush(new Person(sheetId, name, grade));
        audit.change("PERSON_ADDED", sheetId, user, "name=" + person.getName(), "grade=" + grade);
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
            LocalDate gradeFrom) {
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
        people.flush();
        audit.change("PERSON_EDITED", sheetId, user, "name=" + person.getName(), "grade=" + person.gradeOn(today));
        rollup.record(sheetId, user, before);
        return person;
    }

    /** Retires the person from a date; a missing date takes the sheet's today. */
    @Transactional
    public Person retire(String sheetId, String user, Long id, LocalDate from) {
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        person.retire(from == null ? today : from);
        people.flush();
        audit.change("PERSON_RETIRED", sheetId, user, "name=" + person.getName(),
                "from=" + person.getRetiredFrom());
        return person;
    }

    /**
     * Puts the person on hold (`held` true) or takes them off it. While held, their OPEN and PENDING claims
     * count in no live total. Asking for the state they are already in changes nothing.
     */
    @Transactional
    public Person hold(String sheetId, String user, Long id, boolean held) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (person.isHeld() == held) {
            return person;
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.setHeld(held);
        people.flush();
        audit.change(held ? "PERSON_HELD" : "PERSON_RELEASED", sheetId, user, "name=" + person.getName());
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
