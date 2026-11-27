package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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

    /** Every claim on a sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim to a person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String by) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = date != null ? date : sheets.today(sheetId);
        Claim saved = claims.saveAndFlush(new Claim(sheetId, personId, amount, on, note));
        audit.change("CLAIM_ADDED", sheetId, by, "person", person.getName(),
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), "date", on);
        return saved;
    }

    /** Change a claim's amount, date and note; a missing date takes the sheet's today. */
    @Transactional
    public Claim edit(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String by) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        LocalDate on = date != null ? date : sheets.today(sheetId);
        claim.setAmount(amount);
        claim.setDate(on);
        claim.setNote(note);
        Claim saved = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.change("CLAIM_EDITED", sheetId, by, "person", person.getName(),
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), "date", on);
        return saved;
    }

    /**
     * Move a claim to a new status (OPEN, SETTLED or VOID); a move the claim's status does not allow
     * is refused (409) and changes nothing.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        claim.setStatus(next);
        Claim saved = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException("no move back to DRAFT");
        };
        audit.change(event, sheetId, by, "person", person.getName(),
                "amount", claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "date", claim.getDate());
        return saved;
    }
}
