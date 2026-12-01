package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The claims people make on each sheet: added to a person, edited, listed newest first. */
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

    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    @Transactional
    public Claim add(String sheetId, String user, long personId, ClaimRequest request) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Claim claim = new Claim(sheetId, personId, amountOf(request), dateOf(sheetId, request), noteOf(request));
        Claim added = claims.saveAndFlush(claim);
        record("CLAIM_ADDED", user, person, added);
        return added;
    }

    @Transactional
    public Claim update(String sheetId, String user, long claimId, ClaimRequest request) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        claim.set(amountOf(request), dateOf(sheetId, request), noteOf(request));
        Claim edited = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(edited.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        record("CLAIM_EDITED", user, person, edited);
        return edited;
    }

    /**
     * Moves the claim to {@code next} when its status allows it; otherwise refuses (409) and
     * changes nothing.
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        claim.setStatus(next);
        Claim changed = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(changed.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            default -> "CLAIM_VOIDED";
        };
        record(event, user, person, changed);
        return changed;
    }

    /** The amount as the screen shows it (two decimals) and the date as yyyy-mm-dd. */
    private void record(String event, String user, Person person, Claim claim) {
        audit.recordOnCommit(event + " sheet=" + claim.getSheetId() + " by=" + user
                + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + " date=" + claim.getDate());
    }

    /** The amount, already checked to be a number with up to two decimals, kept with two. */
    private static BigDecimal amountOf(ClaimRequest request) {
        return new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** The date given, or the sheet's today when blank; anything else is refused (400). */
    private LocalDate dateOf(String sheetId, ClaimRequest request) {
        String date = request.date() == null ? "" : request.date().strip();
        if (date.isEmpty()) {
            return sheets.today(sheetId);
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }

    private static String noteOf(ClaimRequest request) {
        return request.note() == null ? "" : request.note().strip();
    }
}
