package net.officefloor.hq.app.person;

import java.util.List;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetRepository sheets;

    public PersonService(PersonRepository people, SheetRepository sheets) {
        this.people = people;
        this.sheets = sheets;
    }

    /** The sheet's people, in the order they were added. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheet) {
        requireSheet(sheet);
        return people.findBySheetIdOrderByIdAsc(sheet);
    }

    /** Adds a person to the sheet. */
    @Transactional
    public Person add(String sheet, String name, Grade grade) {
        requireSheet(sheet);
        requireNameFree(sheet, name, null);
        return people.save(new Person(sheet, name, grade));
    }

    /** Changes a person's name and grade. */
    @Transactional
    public Person update(String sheet, Long id, String name, Grade grade) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        requireNameFree(sheet, name, id);
        person.setName(name);
        person.setGrade(grade);
        return person;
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
