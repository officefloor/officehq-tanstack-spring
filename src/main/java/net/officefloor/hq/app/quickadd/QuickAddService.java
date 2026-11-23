package net.officefloor.hq.app.quickadd;

import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The quick-add bar: a draft claim, dated the sheet's today with an empty note, for a person named
 * by typing. A name not on the sheet adds that person first, with the sheet's default grade (A when
 * blank or retired). The whole quick-add is
 * one transaction: a refused claim leaves no new person behind and writes no audit record.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;
    private final SheetRepository sheets;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
            SheetRepository sheets) {
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
        this.sheets = sheets;
    }

    @Transactional
    public Claim add(String sheetId, String user, String name, BigDecimal amount) {
        String trimmed = name.trim();
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, user, trimmed,
                        sheets.findById(sheetId).map(Sheet::gradeForNewPerson).orElse("A"), null, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "");
    }
}
