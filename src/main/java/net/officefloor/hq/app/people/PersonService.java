package net.officefloor.hq.app.people;

import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people kept on each sheet, in the order they were added. A person's name is unique on the
 * sheet (without regard to case or surrounding spaces): a name already in use is refused (409).
 */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;

    public PersonService(PersonRepository people, SheetService sheets) {
        this.people = people;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String name, String grade) {
        sheets.load(sheetId);
        requireFree(sheetId, name, null);
        return save(new Person(sheetId, name, grade));
    }

    @Transactional
    public Person update(String sheetId, long personId, String name, String grade) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        requireFree(sheetId, name, person.getId());
        person.setName(name);
        person.setGrade(grade);
        return save(person);
    }

    /** Refuses a name another person on the sheet (not {@code self}) already has. */
    private void requireFree(String sheetId, String name, Long self) {
        people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw nameInUse();
                });
    }

    private Person save(Person person) {
        try {
            return people.saveAndFlush(person);
        } catch (DataIntegrityViolationException raced) {
            // another user took the name at the same moment: the unique index refused it
            throw nameInUse();
        }
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
    }
}
