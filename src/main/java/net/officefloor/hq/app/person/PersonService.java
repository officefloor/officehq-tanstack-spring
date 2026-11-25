package net.officefloor.hq.app.person;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the list of people on a sheet: adds them and edits their name and grade. */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final EntityManager entityManager;
    private final RollupService rollup;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, EntityManager entityManager,
                         RollupService rollup) {
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
        this.entityManager = entityManager;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        sheets.get(sheetId);
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade) {
        sheets.get(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = name.strip();
        requireUnique(sheetId, null, trimmed);
        Person person = people.saveAndFlush(new Person(sheetId, trimmed, grade));
        audit.recordOnCommit(record("PERSON_ADDED", sheetId, user, person.getName(), person.getFirstGrade()));
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Saves a person's name and grade. {@code version} is the version the editor loaded: when the
     * person has been saved since, the save is refused and nothing is stored. The grade is recorded
     * from {@code gradeFrom} (the sheet's today when none), keeping the grades already recorded;
     * except that a save leaving the grade as it is in force today, with no from-date, records none.
     */
    @Transactional
    public Person edit(String sheetId, String user, Long id, Long version, String name, String grade,
                       LocalDate gradeFrom) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (version != null && version != person.getVersion()) {
            throw new StalePersonException(sheetId, id);
        }
        // Every save makes a new version, even one that changes nothing, and a save racing this
        // one from the same loaded version fails here rather than overwriting it.
        entityManager.lock(person, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        String trimmed = name.strip();
        requireUnique(sheetId, id, trimmed);
        person.setName(trimmed);
        LocalDate today = sheets.today(sheetId);
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            person.setGradeFrom(gradeFrom != null ? gradeFrom : today, grade);
        }
        people.flush();
        audit.recordOnCommit(record("PERSON_EDITED", sheetId, user, person.getName(), person.gradeOn(today)));
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Retires a person from a date (the sheet's today when none is given). From then on they count
     * as retired, whatever the date; no claim dated after it can be added to them.
     */
    @Transactional
    public Person retire(String sheetId, String user, Long id, LocalDate from) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        LocalDate on = from != null ? from : sheets.today(sheetId);
        person.setRetiredFrom(on);
        people.flush();
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " from=" + on);
        return person;
    }

    /**
     * Puts a person on hold, or takes them off hold when they are held. While held, their OPEN
     * claims count in no live total; their SETTLED claims still do.
     */
    @Transactional
    public Person toggleHold(String sheetId, String user, Long id) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        person.setHeld(!person.isHeld());
        people.flush();
        audit.recordOnCommit((person.isHeld() ? "PERSON_HELD" : "PERSON_RELEASED") + " sheet=" + sheetId
                + " by=" + user.strip() + " name=" + person.getName());
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    private static String record(String event, String sheetId, String user, String name, String grade) {
        return event + " sheet=" + sheetId + " by=" + user.strip()
                + " name=" + name + " grade=" + grade;
    }

    /** Refuses a name another person on the sheet (other than {@code self}) already has. */
    private void requireUnique(String sheetId, Long self, String name) {
        boolean taken = people.findBySheetIdAndNameIgnoreCase(sheetId, name).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken) {
            throw new DuplicatePersonNameException(sheetId, name);
        }
    }
}
