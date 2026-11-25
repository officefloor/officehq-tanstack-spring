package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The quick-add bar: adds a DRAFT claim of an amount, dated the sheet's today with an empty note,
 * to the person of a typed name (matched ignoring case and surrounding spaces), first adding that
 * person with grade A when the name is not on the sheet. It is one change: the person and claim
 * rules apply as on their own forms, and when any of them refuses nothing is stored or audited.
 */
@Service
public class QuickAddService {

    static final String NEW_PERSON_GRADE = "A";

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;
    private final SheetService sheets;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
                           SheetService sheets) {
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
        this.sheets = sheets;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, BigDecimal amount) {
        sheets.get(sheetId);
        String trimmed = name.strip();
        Person person = people.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).stream()
                .findFirst()
                .orElseGet(() -> personService.add(sheetId, user, trimmed, NEW_PERSON_GRADE, null, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "", null);
    }
}
