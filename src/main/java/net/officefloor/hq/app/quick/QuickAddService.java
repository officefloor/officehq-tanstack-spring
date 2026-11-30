package net.officefloor.hq.app.quick;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The people list's quick-add: a DRAFT claim of an amount, dated the sheet's today with an empty
 * note, for the person named — created first, with grade A, when the name is not on the sheet.
 * The whole quick-add is one change: when the claim is refused, the new person is not kept and
 * nothing is recorded.
 */
@Service
public class QuickAddService {

    /** The grade a person created by a quick-add takes. */
    static final String NEW_PERSON_GRADE = "A";

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;

    private final ViewerGuard viewers;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService, ViewerGuard viewers) {
        this.viewers = viewers;
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, BigDecimal amount) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .orElseGet(() -> personService.add(sheetId, user, name, NEW_PERSON_GRADE, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
