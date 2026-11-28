package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.grade.GradeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The quick-add bar: a DRAFT claim for a person named by typing, dated the sheet's entry date (else its today) with an
 * empty note. A name not on the sheet adds that person first, with the sheet's default grade (A unless set). The whole quick-add is
 * one change: a refused claim leaves no new person behind and writes nothing.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;
    private final GradeService sheets;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
            GradeService sheets) {
        this.sheets = sheets;
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim add(String sheetId, String name, BigDecimal amount, String by) {
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                .orElseGet(() -> personService.add(sheetId, name, sheets.defaultGrade(sheetId), null, null, by));
        return claimService.add(sheetId, person.getId(), amount, null, "", by);
    }
}
