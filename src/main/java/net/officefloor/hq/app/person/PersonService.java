package net.officefloor.hq.app.person;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The people kept on each sheet. */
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
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade) {
        sheets.load(sheetId, user);
        String trimmed = name.trim();
        requireUnique(sheetId, trimmed, -1L);
        Person saved = people.saveAndFlush(new Person(sheetId, trimmed, grade));
        audit("PERSON_ADDED", sheetId, user, saved);
        return saved;
    }

    @Transactional
    public Person update(String sheetId, String user, long id, Long version, String name, String grade) {
        Person person = people.findForUpdateByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (version == null || version != person.getVersion()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                    "Someone else saved this person since it was loaded");
        }
        String trimmed = name.trim();
        requireUnique(sheetId, trimmed, id);
        person.setName(trimmed);
        person.setGrade(grade);
        Person saved = people.saveAndFlush(person);
        audit("PERSON_EDITED", sheetId, user, saved);
        return saved;
    }

    private void audit(String event, String sheetId, String user, Person person) {
        audit.recordOnCommit(event + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " grade=" + person.getGrade());
    }

    /** Refuses a name already used by another person on the sheet (ignoring case). */
    private void requireUnique(String sheetId, String name, long exceptId) {
        if (people.existsBySheetIdAndNameIgnoreCaseAndIdNot(sheetId, name, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That name is already in use");
        }
    }
}
