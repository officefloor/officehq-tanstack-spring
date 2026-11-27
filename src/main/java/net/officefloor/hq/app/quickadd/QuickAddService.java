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
 * Quick-add: a DRAFT claim, dated the sheet's today with an empty note, for the person with the typed
 * name (ignoring case and surrounding spaces), who is first added with the sheet's default grade (A when none) when not on the sheet.
 * One transaction: a refused claim rolls back the new person too, and nothing is audited.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;
    private final SheetService sheets;

    private final net.officefloor.hq.app.grade.GradeService grades;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
            SheetService sheets, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.people = people;
        this.sheets = sheets;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim quickAdd(String sheetId, String name, BigDecimal amount, String user) {
        String trimmed = name.strip();
        Person person = personService.findByNameOrAlias(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, trimmed, grades.defaultGrade(sheetId), user));
        return claimService.add(sheetId, person.getId(), amount, null, "", user);
    }
}
