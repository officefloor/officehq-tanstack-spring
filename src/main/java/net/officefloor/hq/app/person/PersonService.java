package net.officefloor.hq.app.person;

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

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        sheets.get(sheetId);
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String name, String grade) {
        sheets.get(sheetId);
        String trimmed = name.strip();
        requireUnique(sheetId, trimmed, null);
        return people.save(new Person(sheetId, trimmed, grade));
    }

    @Transactional
    public Person update(String sheetId, Long id, String name, String grade) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String trimmed = name.strip();
        requireUnique(sheetId, trimmed, person.getId());
        person.setName(trimmed);
        person.setGrade(grade);
        return people.save(person);
    }

    /** Refuses a name already used by another person on the sheet (ignoring case). */
    private void requireUnique(String sheetId, String name, Long self) {
        boolean taken = people.findBySheetIdAndNameIgnoreCase(sheetId, name).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Name already in use");
        }
    }
}
