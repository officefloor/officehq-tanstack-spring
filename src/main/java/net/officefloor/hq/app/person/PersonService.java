package net.officefloor.hq.app.person;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the list of people on a sheet: adds them and edits their name and grade. */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit) {
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        sheets.get(sheetId);
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade) {
        sheets.get(sheetId);
        String trimmed = name.strip();
        requireUnique(sheetId, null, trimmed);
        Person person = people.saveAndFlush(new Person(sheetId, trimmed, grade));
        audit.recordOnCommit(record("PERSON_ADDED", sheetId, user, person));
        return person;
    }

    @Transactional
    public Person edit(String sheetId, String user, Long id, String name, String grade) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String trimmed = name.strip();
        requireUnique(sheetId, id, trimmed);
        person.setName(trimmed);
        person.setGrade(grade);
        people.flush();
        audit.recordOnCommit(record("PERSON_EDITED", sheetId, user, person));
        return person;
    }

    private static String record(String event, String sheetId, String user, Person person) {
        return event + " sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " grade=" + person.getGrade();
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
