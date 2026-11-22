package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quick-add: a DRAFT claim of an amount, dated the sheet's entry date (when set, else its today) with an empty note, for a person
 * named by typed text, their name or one of their aliases (surrounding spaces and case ignored). A name not on the sheet adds the
 * person first, with the sheet's default grade. The whole quick-add is one transaction: a refused claim leaves no new
 * person behind and writes nothing.
 */
@Service
public class QuickAddService {

    private final PersonService people;
    private final ClaimService claims;
    private final RollupService rollup;
    private final SheetService sheets;

    public QuickAddService(PersonService people, ClaimService claims,
            RollupService rollup, SheetService sheets) {
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional
    public Claim quickAdd(String sheet, String user, String name, BigDecimal amount) {
        // Each step is its own change, followed by the figures it moved, as when made on its form.
        Person person = rollup.change(sheet, user,
                () -> people.findByNameOrAlias(sheet, name)
                        .orElseGet(() -> people.add(sheet, user, name.strip(), sheets.defaultGrade(sheet))));
        return rollup.change(sheet, user, () -> claims.add(sheet, user, person.getId(), amount, null, "", null));
    }
}
