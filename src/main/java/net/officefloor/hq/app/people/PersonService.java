package net.officefloor.hq.app.people;

import java.util.List;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;

    public PersonService(PersonRepository people, SheetService sheets) {
        this.people = people;
        this.sheets = sheets;
    }

    /** The sheet's people in the order they were added. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Add a person to the sheet. */
    @Transactional
    public Person add(String sheetId, String user, String name, Grade grade) {
        sheets.load(sheetId, user);
        String trimmed = uniqueName(sheetId, name, null);
        return people.saveAndFlush(new Person(sheetId, trimmed, grade));
    }

    /** Change a person's name and grade. */
    @Transactional
    public Person update(String sheetId, long id, String name, Grade grade) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        person.setName(uniqueName(sheetId, name, id));
        person.setGrade(grade);
        return people.saveAndFlush(person);
    }

    /** The name without surrounding spaces; refused when another person on the sheet has it, ignoring case. */
    private String uniqueName(String sheetId, String name, Long exceptId) {
        String trimmed = name.trim();
        if (people.nameInUse(sheetId, trimmed, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
        }
        return trimmed;
    }
}
