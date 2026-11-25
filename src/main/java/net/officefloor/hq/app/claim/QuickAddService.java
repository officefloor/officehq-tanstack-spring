package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The quick-add bar: a DRAFT claim for a person named by typed text, creating them (the sheet's default grade, or A when that is retired) when
 *  the name is not on the sheet (a person is found by their name or one of their aliases). The whole quick-add is one change: a refused claim rolls back the
 *  person it created, and (audit being written on commit) records nothing. */
@Service
public class QuickAddService {

    private final SheetService sheets;
    private final PersonService personService;
    private final ClaimService claimService;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public QuickAddService(SheetService sheets, PersonService personService,
            ClaimService claimService, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.sheets = sheets;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim quickAdd(String sheetId, String user, String name, BigDecimal amount) {
        // Lock the sheet first so two quick-adds of the same new name do not race.
        String grade = grades.defaultGrade(sheetId, sheets.lock(sheetId, user));
        String trimmed = name.strip();
        Person person = personService.findByNameOrAlias(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, user, trimmed, grade, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
