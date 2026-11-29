package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets, Audit audit) {
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim for the person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date,
            String note) {
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        Claim claim = claims.saveAndFlush(new Claim(sheetId, personId, amount, date == null ? today : date, note));
        auditClaim("CLAIM_ADDED", user, person, claim);
        return claim;
    }

    /** Save a claim's editor; a missing date takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, String user, Long id, BigDecimal amount, LocalDate date,
            String note) {
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        claim.update(amount, date == null ? today : date, note);
        claims.flush();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        auditClaim("CLAIM_EDITED", user, person, claim);
        return claim;
    }

    /** Records a claim change: the person's name, the amount with two decimals and the date. */
    private void auditClaim(String event, String user, Person person, Claim claim) {
        audit.change(event, claim.getSheetId(), user, "person=" + person.getName(),
                "amount=" + claim.getAmount().setScale(2).toPlainString(), "date=" + claim.getDate());
    }
}
