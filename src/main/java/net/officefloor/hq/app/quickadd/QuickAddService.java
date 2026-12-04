package net.officefloor.hq.app.quickadd;

import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRequest;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.grades.GradeService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonService;
import net.officefloor.hq.app.sheet.SheetSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quick-add: a DRAFT claim of the amount, dated the sheet's entry date while one is set, else its today, with an empty note, for the
 * person of that name or alias (matched as names are compared for uniqueness), who is first added with
 * the sheet's default grade (A unless set, or when it is retired) when not on the sheet. It is one change: the person and the claim go through the same
 * rules as their forms, and a refusal of either rolls back both (and their audit records).
 */
@Service
public class QuickAddService {

    private final PersonService personService;
    private final ClaimService claims;
    private final SheetSettings settings;
    private final GradeService grades;

    public QuickAddService(PersonService personService, ClaimService claims, SheetSettings settings,
            GradeService grades) {
        this.grades = grades;
        this.personService = personService;
        this.claims = claims;
        this.settings = settings;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, String amount) {
        Person person = personService.findByNameOrAlias(sheetId, name)
                .orElseGet(() -> personService.add(sheetId, user, name, 
                        grades.defaultGrade(sheetId, settings.defaultGrade(sheetId)), null));
        return claims.add(sheetId, user, person.getId(), new ClaimRequest(amount, "", "", null));
    }
}
