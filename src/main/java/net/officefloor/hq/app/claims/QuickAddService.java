package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.people.PersonService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The quick-add bar: a DRAFT claim of an amount, dated the sheet's today with an empty note, for the person
 * of a typed name or alias (matched trimmed and ignoring case) — added first with the sheet's default grade when the sheet has no one
 * of that name. One transaction: a refused claim leaves no new person behind and writes nothing.
 */
@Service
public class QuickAddService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimService claimService;
    private final net.officefloor.hq.app.settings.SettingService settings;

    public QuickAddService(PersonRepository people, PersonService personService, ClaimService claimService,
                           net.officefloor.hq.app.settings.SettingService settings) {
        this.settings = settings;
        this.people = people;
        this.personService = personService;
        this.claimService = claimService;
    }

    @Transactional
    public Claim quickAdd(String sheetId, String user, String name, BigDecimal amount) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name required");
        }
        Person person = personService.findByNameOrAlias(sheetId, trimmed)
                .orElseGet(() -> personService.add(sheetId, user, trimmed, settings.defaultGrade(sheetId), null, null));
        return claimService.add(sheetId, user, person.getId(), amount, null, "", null, null);
    }
}
