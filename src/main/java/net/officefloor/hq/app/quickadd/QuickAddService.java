package net.officefloor.hq.app.quickadd;

import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRequest;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.people.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quick-add: a DRAFT claim of the amount, dated the sheet's entry date while one is set, else its today, with an empty note, for the
 * person of that name (matched as names are compared for uniqueness), who is first added with
 * grade A when not on the sheet. It is one change: the person and the claim go through the same
 * rules as their forms, and a refusal of either rolls back both (and their audit records).
 */
@Service
public class QuickAddService {

    private static final String NEW_PERSON_GRADE = "A";

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claims;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claims) {
        this.people = people;
        this.personService = personService;
        this.claims = claims;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, String amount) {
        Person person = people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .orElseGet(() -> personService.add(sheetId, user, name, NEW_PERSON_GRADE, null));
        return claims.add(sheetId, user, person.getId(), new ClaimRequest(amount, "", "", null));
    }
}
