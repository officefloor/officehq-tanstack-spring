package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quick-add: a DRAFT claim of an amount, dated the sheet's entry date (when set, else its today) with an empty note, for a person
 * named by typed text (surrounding spaces and case ignored). A name not on the sheet adds the
 * person first, with grade A. The whole quick-add is one transaction: a refused claim leaves no new
 * person behind and writes nothing.
 */
@Service
public class QuickAddService {

    private final PersonRepository peopleStore;
    private final PersonService people;
    private final ClaimService claims;
    private final RollupService rollup;

    public QuickAddService(PersonRepository peopleStore, PersonService people, ClaimService claims,
            RollupService rollup) {
        this.peopleStore = peopleStore;
        this.people = people;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional
    public Claim quickAdd(String sheet, String user, String name, BigDecimal amount) {
        // Each step is its own change, followed by the figures it moved, as when made on its form.
        Person person = rollup.change(sheet, user,
                () -> peopleStore.findBySheetIdAndNameKey(sheet, Person.keyOf(name))
                        .orElseGet(() -> people.add(sheet, user, name.strip(), Grade.A)));
        return rollup.change(sheet, user, () -> claims.add(sheet, user, person.getId(), amount, null, "", null));
    }
}
