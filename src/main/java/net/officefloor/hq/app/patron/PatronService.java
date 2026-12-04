package net.officefloor.hq.app.patron;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The patrons each person on a sheet has named. */
@Service
public class PatronService {

    /** A person and one of their patrons. */
    public record Link(long personId, long patronId) {
    }

    private final PatronageRepository patronages;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PatronService(PatronageRepository patronages, PersonRepository people, SheetService sheets, Audit audit) {
        this.patronages = patronages;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Every person-patron link on the sheet, in the order they were named. */
    @Transactional
    public List<Link> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return patronages.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> new Link(p.getPersonId(), p.getPatronId()))
                .toList();
    }

    /**
     * Name another person on the sheet as the person's patron. Refused (409) for the person
     * themselves or a patron they already have; 404 when either is not on the sheet.
     */
    @Transactional
    public Link add(String sheetId, String user, long personId, long patronId) {
        sheets.load(sheetId, user);
        Person person = find(sheetId, personId);
        Person patron = find(sheetId, patronId);
        if (person.getId().equals(patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A person cannot be their own patron");
        }
        if (patronages.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw alreadyPatron();
        }
        try {
            patronages.saveAndFlush(new Patronage(sheetId, person.getId(), patron.getId()));
        } catch (DataIntegrityViolationException e) {
            throw alreadyPatron();
        }
        audit.change("PATRON_ADDED", sheetId, user, "name=" + person.getName(), "patron=" + patron.getName());
        return new Link(person.getId(), patron.getId());
    }

    private Person find(String sheetId, long id) {
        return people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }

    private static ResponseStatusException alreadyPatron() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "That person is already a patron");
    }
}
