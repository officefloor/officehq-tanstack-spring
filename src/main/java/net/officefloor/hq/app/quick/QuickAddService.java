package net.officefloor.hq.app.quick;

import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The people list's quick-add: a DRAFT claim of an amount, dated the sheet's today with an empty
 * note, for the person named — created first, with the sheet's default grade (A while that grade is retired), when the name is not on
 * the sheet.
 * The whole quick-add is one change: when the claim is refused, the new person is not kept and
 * nothing is recorded.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;

    private final ViewerGuard viewers;
    private final AccessService access;
    private final GradeService grades;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
            ViewerGuard viewers, AccessService access, GradeService grades) {
        this.grades = grades;
        this.viewers = viewers;
        this.access = access;
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, BigDecimal amount) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                .orElseGet(() -> personService.add(sheetId, user, name,
                        grades.choosableDefault(sheetId, access.defaultGrade(sheetId)), null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
