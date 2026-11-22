package net.officefloor.hq.app.patron;

import java.math.BigDecimal;
import java.math.RoundingMode;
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

    /** A patron and their share (out of 100.00) of the person's backing. */
    public record PatronShare(Long patronId, BigDecimal share) {
    }

    private static final BigDecimal WHOLE = new BigDecimal("100.00");

    /**
     * Each person's patrons with their shares, by person id, in the order named; a person with none
     * is left out. 100.00 is split equally in the order named, each share rounded half to even to two
     * places, and the remainder goes to the first-named patron.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<PatronShare>> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Map<Long, List<Long>> named = new LinkedHashMap<>();
        for (Patron p : patrons.findBySheetIdOrderByIdAsc(sheet)) {
            named.computeIfAbsent(p.getPersonId(), k -> new ArrayList<>()).add(p.getPatronId());
        }
        Map<Long, List<PatronShare>> out = new LinkedHashMap<>();
        named.forEach((person, ids) -> out.put(person, shares(ids)));
        return out;
    }

    /** Splits 100.00 among the patrons named in order; the first named takes the remainder. */
    public static List<PatronShare> shares(List<Long> ids) {
        List<PatronShare> out = new ArrayList<>();
        if (ids.isEmpty()) {
            return out;
        }
        BigDecimal each = WHOLE.divide(BigDecimal.valueOf(ids.size()), 2, RoundingMode.HALF_EVEN);
        BigDecimal remainder = WHOLE.subtract(each.multiply(BigDecimal.valueOf(ids.size())));
        for (int i = 0; i < ids.size(); i++) {
            out.add(new PatronShare(ids.get(i), i == 0 ? each.add(remainder) : each));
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
