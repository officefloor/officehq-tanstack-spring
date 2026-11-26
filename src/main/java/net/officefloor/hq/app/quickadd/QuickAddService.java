package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quick-add: a DRAFT claim, dated the sheet's today with an empty note, for the person with the typed
 * name (ignoring case and surrounding spaces), who is first added with grade A when not on the sheet.
 * One transaction: a refused claim rolls back the new person too, and nothing is audited.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService) {
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim quickAdd(String sheetId, String name, BigDecimal amount, String user) {
        String trimmed = name.strip();
        Person person = people.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).stream().findFirst()
                .orElseGet(() -> personService.add(sheetId, trimmed, "A", user));
        return claimService.add(sheetId, person.getId(), amount, null, "", user);
    }
}
