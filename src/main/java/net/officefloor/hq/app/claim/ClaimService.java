package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.context.ApplicationEventPublisher;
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
    private final ApplicationEventPublisher events;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets,
            ApplicationEventPublisher events) {
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.events = events;
    }

    /** Every claim on the sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.get(sheetId);
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim to a person on the sheet; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String user) {
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Claim saved = claims.save(new Claim(sheetId, personId, amount, date != null ? date : today, clean(note)));
        audit("CLAIM_ADDED", sheetId, user, person, saved);
        return saved;
    }

    /** Change a claim's amount, date and note; a missing date takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String user) {
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        claim.setAmount(amount);
        claim.setDate(date != null ? date : today);
        claim.setNote(clean(note));
        Claim saved = claims.save(claim);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        audit("CLAIM_EDITED", sheetId, user, person, saved);
        return saved;
    }

    /**
     * Move a claim to a new status: DRAFT to OPEN, OPEN to SETTLED, DRAFT or OPEN to VOID. Any other
     * move is refused and changes nothing.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (!claim.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot become " + next);
        }
        claim.setStatus(next);
        Long number = claim.getNumber();
        if (next == ClaimStatus.OPEN) {
            claim.setNumber(sheets.nextClaimNumber(sheetId));
            number = claim.getNumber();
        } else if (next == ClaimStatus.VOID) {
            // The number is cleared, and never given to another claim; the audit line keeps it.
            claim.setNumber(null);
        }
        Claim saved = claims.save(claim);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException();
        };
        audit(event, sheetId, user, person, saved, number);
        return saved;
    }

    /** Records the change; it is written to the audit file only if the transaction commits. */
    private void audit(String event, String sheetId, String user, Person person, Claim c) {
        audit(event, sheetId, user, person, c, c.getNumber());
    }

    /** As above, with the claim's number (if it has one) at the end of the line. */
    private void audit(String event, String sheetId, String user, Person person, Claim c, Long number) {
        List<String> fields = new java.util.ArrayList<>(List.of(
                "person=" + person.getName(),
                "amount=" + c.getAmount().setScale(2).toPlainString(),
                "date=" + c.getDate()));
        if (number != null) {
            fields.add("number=" + number);
        }
        events.publishEvent(new AuditEvent(event, sheetId, user.strip(), fields.toArray(String[]::new)));
    }

    private static String clean(String note) {
        return note == null ? "" : note.strip();
    }
}
