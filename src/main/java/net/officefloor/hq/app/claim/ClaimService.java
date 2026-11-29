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

    /** Change a claim's status; refused (writing nothing) when its current status does not allow it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        claim.changeStatus(next);
        Long number = claim.getNumber();
        if (next == ClaimStatus.OPEN) {
            number = sheets.nextClaimNumber(sheetId);
            claim.setNumber(number);
        } else if (next == ClaimStatus.VOID) {
            claim.setNumber(null);
        }
        claims.flush();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException();
        };
        auditClaim(event, user, person, claim, number);
        return claim;
    }

    private void auditClaim(String event, String user, Person person, Claim claim) {
        auditClaim(event, user, person, claim, claim.getNumber());
    }

    /** Records a claim change: the person's name, the amount with two decimals, the date and its number if any. */
    private void auditClaim(String event, String user, Person person, Claim claim, Long number) {
        String person_ = "person=" + person.getName();
        String amount = "amount=" + claim.getAmount().setScale(2).toPlainString();
        String date = "date=" + claim.getDate();
        if (number == null) {
            audit.change(event, claim.getSheetId(), user, person_, amount, date);
        } else {
            audit.change(event, claim.getSheetId(), user, person_, amount, date, "number=" + number);
        }
    }
}
