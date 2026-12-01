package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.rates.RateRepository;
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
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates,
            SheetService sheets, Audit audit) {
        this.claims = claims;
        this.people = people;
        this.rates = rates;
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
     * changes nothing. Opening records who opened it; that user's settle is refused (403).
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // four eyes: the user who opened a claim may not also settle it
        if (next == ClaimStatus.SETTLED && user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "a claim cannot be settled by the user who opened it");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // the number this claim had, for the audit line of a void
        Long number = claim.getNumber();
        claim.setStatus(next);
        if (next == ClaimStatus.OPEN) {
            number = sheets.takeClaimNumber(sheetId);
            claim.setNumber(number);
            claim.setOpenedBy(user);
        } else if (next == ClaimStatus.VOID) {
            claim.setNumber(null);
        } else if (next == ClaimStatus.SETTLED) {
            // settling fixes the due: the figure it has now, kept whatever the rates do later
            claim.setSettledDue(dueNow(sheetId, person, claim));
        }
        Claim changed = claims.saveAndFlush(claim);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            default -> "CLAIM_VOIDED";
        };
        String extra = next == ClaimStatus.SETTLED
                ? " due=" + (changed.getSettledDue() == null ? "n/a" : changed.getSettledDue().toPlainString())
                : "";
        record(event, user, person, changed, number, extra);
        return changed;
    }

    /** The amount as the screen shows it (two decimals), the date as yyyy-mm-dd, and the number if any. */
    private void record(String event, String user, Person person, Claim claim) {
        record(event, user, person, claim, claim.getNumber(), "");
    }

    /**
     * As above, with number=<number> when the claim has (or had) a number, then {@code extra}
     * (any further fields, each with its leading space).
     */
    private void record(String event, String user, Person person, Claim claim, Long number, String extra) {
        audit.recordOnCommit(event + " sheet=" + claim.getSheetId() + " by=" + user
                + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + " date=" + claim.getDate()
                + (number == null ? "" : " number=" + number)
                + extra);
    }

    /**
     * The claim's due now: its amount at the rate of its person's grade in force on the claim's
     * date (a percent), rounded half to even to two decimals; null (n/a) when no rate applies then.
     */
    private BigDecimal dueNow(String sheetId, Person person, Claim claim) {
        return rates.findInForce(sheetId, person.getGrade(), claim.getDate())
                .map(rate -> claim.getAmount().multiply(rate.getRate())
                        .divide(BigDecimal.valueOf(100))
                        .setScale(2, RoundingMode.HALF_EVEN))
                .orElse(null);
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
