package net.officefloor.hq.app.patron;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Patrons: a person names other people on the sheet as their patrons, one at a time. */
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

    /** Each person's patrons' ids, by person id, in the order named; a person with none is left out. */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Map<Long, List<Long>> out = new LinkedHashMap<>();
        for (Patron p : patrons.findBySheetIdOrderByIdAsc(sheet)) {
            out.computeIfAbsent(p.getPersonId(), k -> new ArrayList<>()).add(p.getPatronId());
        }
        return out;
    }

    /** Names {@code patronId} as a patron of {@code personId}, writing PATRON_ADDED. */
    @Transactional
    public Patron add(String sheet, String user, Long personId, Long patronId) {
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        Person patron = people.findByIdAndSheetId(patronId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, patronId));
        if (person.getId().equals(patron.getId())) {
            throw new PatronRefusedException(person.getName() + " cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(personId, patronId)) {
            throw new PatronRefusedException(patron.getName() + " is already a patron of " + person.getName());
        }
        Patron saved = patrons.saveAndFlush(new Patron(sheet, personId, patronId));
        audit.recordOnCommit("PATRON_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " patron=" + patron.getName());
        return saved;
    }
}
