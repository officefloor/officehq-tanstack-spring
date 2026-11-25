package net.officefloor.hq.app.patron;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps each person's patrons: other people on the sheet they name, one at a time. */
@Service
public class PatronService {

    private final PatronRepository patrons;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PatronService(PatronRepository patrons, PersonRepository people, SheetService sheets, Audit audit) {
        this.patrons = patrons;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Patron> list(String sheetId) {
        sheets.get(sheetId);
        return patrons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Names {@code patronId} as one of the person's patrons. Refused when it is the person
     * themselves or already one of their patrons.
     */
    @Transactional
    public Patron add(String sheetId, String user, Long personId, Long patronId) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, patronId));
        if (person.getId().equals(patron.getId())) {
            throw new BadPatronException("A person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(personId, patronId)) {
            throw new BadPatronException(patron.getName() + " is already a patron of " + person.getName());
        }
        Patron saved = patrons.saveAndFlush(new Patron(sheetId, personId, patronId));
        audit.recordOnCommit("PATRON_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " patron=" + patron.getName());
        return saved;
    }
}
