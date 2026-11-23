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
 * The quick-add bar: a draft claim, dated the sheet's today with an empty note, for a person named
 * by typing. A name not on the sheet adds that person first, with grade A. The whole quick-add is
 * one transaction: a refused claim leaves no new person behind and writes no audit record.
 */
@Service
public class QuickAddService {

    static final String NEW_PERSON_GRADE = "A";

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService) {
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, BigDecimal amount) {
        String trimmed = name.trim();
        Person person = people.findBySheetIdAndNameIgnoreCase(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, user, trimmed, NEW_PERSON_GRADE, null, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
