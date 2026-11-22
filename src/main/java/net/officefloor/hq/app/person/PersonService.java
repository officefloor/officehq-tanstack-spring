package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final Audit audit;

    public PersonService(PersonRepository people, SheetRepository sheets, SheetService sheetService, Audit audit) {
        this.people = people;
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.audit = audit;
    }

    /** The sheet's people, in the order they were added. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheet) {
        requireSheet(sheet);
        return people.findBySheetIdOrderByIdAsc(sheet);
    }

    /** Adds a person to the sheet. */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade) {
        requireSheet(sheet);
        requireNameFree(sheet, name, null);
        Person person = people.saveAndFlush(new Person(sheet, name, grade));
        record("PERSON_ADDED", sheet, user, person, sheetService.today(sheet));
        return person;
    }

    /**
     * Changes a person's name and grade, refused when the person is no longer at {@code version}
     * (someone else saved it since the editor loaded it).
     */
    @Transactional
    public Person update(String sheet, String user, Long id, long version, String name, Grade grade,
            LocalDate gradeFrom) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (person.getVersion() != version) {
            throw new PersonStaleException(sheet, id);
        }
        requireNameFree(sheet, name, id);
        person.setName(name);
        LocalDate today = sheetService.today(sheet);
        // a blank from-date leaving the grade as the row showed it records nothing
        if (gradeFrom != null || grade != person.gradeOn(today)) {
            person.setGradeFrom(grade, gradeFrom != null ? gradeFrom : today);
        }
        try {
            people.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            // saved by someone else between the read above and this write
            throw new PersonStaleException(sheet, id);
        }
        record("PERSON_EDITED", sheet, user, person, today);
        return person;
    }

    /** Retires a person from a date; a missing date takes the sheet's today. */
    @Transactional
    public Person retire(String sheet, String user, Long id, LocalDate from) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        LocalDate on = from != null ? from : sheetService.today(sheet);
        person.retire(on);
        people.flush();
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " from=" + on);
        return person;
    }

    /**
     * Puts a person on hold from a date (missing: the sheet's today) to an optional to-date, refused
     * when the to-date is before the from-date.
     */
    @Transactional
    public Person hold(String sheet, String user, Long id, LocalDate from, LocalDate to) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        LocalDate on = from != null ? from : sheetService.today(sheet);
        if (to != null && to.isBefore(on)) {
            throw new HoldRefusedException(person.getName(), on, to);
        }
        person.hold(new PersonHold(on, to));
        people.flush();
        audit.recordOnCommit("PERSON_HELD sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " from=" + on);
        return person;
    }

    private void record(String event, String sheet, String user, Person person, LocalDate today) {
        audit.recordOnCommit(event + " sheet=" + sheet + " by=" + user.strip()
                + " name=" + person.getName() + " grade=" + person.gradeOn(today));
    }

    /** Refuses a name another person on the sheet (other than {@code self}) already has. */
    private void requireNameFree(String sheet, String name, Long self) {
        people.findBySheetIdAndNameKey(sheet, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new PersonNameTakenException(sheet, name.strip());
                });
    }

    private void requireSheet(String sheet) {
        if (!sheets.existsById(sheet)) {
            throw new SheetNotFoundException(sheet);
        }
    }
}
