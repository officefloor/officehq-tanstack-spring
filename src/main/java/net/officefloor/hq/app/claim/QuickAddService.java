package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The quick-add bar: a DRAFT claim for a person named by typed text, creating them (grade A) when
 *  the name is not on the sheet. The whole quick-add is one change: a refused claim rolls back the
 *  person it created, and (audit being written on commit) records nothing. */
@Service
public class QuickAddService {

    static final String NEW_PERSON_GRADE = "A";

    private final SheetService sheets;
    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;

    public QuickAddService(SheetService sheets, PersonRepository people, PersonService personService,
            ClaimService claimService) {
        this.sheets = sheets;
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim quickAdd(String sheetId, String user, String name, BigDecimal amount) {
        // Lock the sheet first so two quick-adds of the same new name do not race.
        sheets.lock(sheetId, user);
        String trimmed = name.strip();
        Person person = people.findFirstBySheetIdAndNameIgnoreCase(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, user, trimmed, NEW_PERSON_GRADE, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
