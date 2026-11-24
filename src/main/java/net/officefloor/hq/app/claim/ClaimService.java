package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodService periods;
    private final RoleService roles;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, RoleService roles) {
        this.roles = roles;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional
    public List<Claim> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Adds a claim for a person on the sheet; a blank date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note) {
        return add(sheetId, user, personId, amount, date, note, null);
    }

    /** Adds a claim; a negative amount is a correction of the named SETTLED claim of the person. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        corrects = correctsKey(corrects);
        LocalDate today = sheets.lock(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        periods.requireOpenOn(sheetId, date != null ? date : today);
        requireNotRetiredOn(person, date != null ? date : today);
        requireCorrects(sheetId, personId, amount, corrects);
        Claim claim = new Claim(sheetId, personId, scaled(amount), date != null ? date : today, note(note));
        claim.setCorrects(corrects);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_ADDED", sheetId, user, person, saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Changes a draft claim's amount, date and note, refusing (409) any other claim; a blank date
     *  takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        corrects = correctsKey(corrects);
        LocalDate today = sheets.lock(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // Only a draft may be edited: to change an open claim, void it and add a new one.
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited");
        }
        // Neither the date it has nor the one it would take may be in a closed period.
        periods.requireOpenOn(sheetId, claim.getDate());
        periods.requireOpenOn(sheetId, date != null ? date : today);
        requireNotRetiredOn(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person")),
                date != null ? date : today);
        requireCorrects(sheetId, claim.getPersonId(), amount, corrects);
        claim.setAmount(scaled(amount));
        claim.setCorrects(corrects);
        claim.setDate(date != null ? date : today);
        claim.setNote(note(note));
        Claim saved = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.recordChange(entry("CLAIM_EDITED", sheetId, user, person, saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Moves a claim to the given status, refusing (409) a change its current status does not allow,
     *  and refusing the user who opened a claim to settle it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus next) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDate());
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // Four eyes: the user who opened a claim may not settle it.
        if (next == ClaimStatus.SETTLED && user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot settle it");
        }
        // The number the claim has (or takes on opening) goes on its audit line; a voided claim keeps
        // it (numbers are never reused).
        String number = next == ClaimStatus.OPEN ? nextNumber(sheet, user, claim.getDate()) : claim.getNumber();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // Settling fixes the due at the rate, for the grade in force on the claim's date, in force on the claim's date; with no such
        // rate it stays live (n/a). A claim bound by a statement fixes the figure it was bound to.
        // The late charge the claim has on the sheet's today is frozen in with it.
        // Rounded by the policy for the claim's rounding date (a correction: the date of the claim it corrects).
        RoundingMode rounding = sheet.roundingFor(roundingDate(sheetId, claim));
        BigDecimal settledDue = next != ClaimStatus.SETTLED ? null : sheet.withLateCharge(claim.isStated() ? claim.getStatedDue()
                : rates.findInForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate())
                        .map(Rate::getPct)
                        .map(pct -> Sheet.liveDue(claim.getAmount(), pct, sheet.getFloor(), rounding))
                        .orElse(null), claim.getDate(), claim.getStatus() == ClaimStatus.OPEN, rounding);
        // A clerk settles only a claim whose due is within the sheet's clerk limit.
        if (next == ClaimStatus.SETTLED) {
            roles.requireMaySettle(sheet, user, settledDue);
        }
        claim.setStatus(next);
        claim.setNumber(number);
        if (next == ClaimStatus.OPEN) {
            claim.setOpenedBy(user);
        }
        if (next == ClaimStatus.SETTLED) {
            claim.setSettledDue(settledDue);
        }
        Claim saved = claims.saveAndFlush(claim);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException();
        };
        String due = next == ClaimStatus.SETTLED
                ? " due=" + (saved.getSettledDue() == null ? "n/a" : saved.getSettledDue().setScale(2).toPlainString())
                : "";
        audit.recordChange(entry(event, sheetId, user, person, saved) + (number != null ? " number=" + number : "") + due);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** The date that decides how the claim rounds: for a correction, the date of the claim it corrects. */
    @Transactional
    public LocalDate roundingDate(String sheetId, Claim claim) {
        return claim.getCorrects() == null ? claim.getDate()
                : Claim.roundingDate(claim, claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId()));
    }

    /** The number a claim dated {@code date} takes on opening. While the sheet's period numbering is
     *  on (a from-date on or before the sheet's today) it is numbered within its period,
     *  {@code <period>-<n>} from 1 in each period, or {@code X-<n>} when in no period; otherwise it
     *  takes the sheet-wide number. The caller holds the sheet row locked, so numbers do not clash. */
    private String nextNumber(Sheet sheet, String user, LocalDate date) {
        LocalDate from = sheet.getPeriodNumberingFrom();
        if (from == null || sheet.getToday().isBefore(from)) {
            return Long.toString(sheets.takeClaimNumber(sheet.getId(), user));
        }
        String prefix = periods.periodOn(sheet.getId(), date).map(p -> p.getName()).orElse("X") + "-";
        long last = 0;
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheet.getId())) {
            String n = c.getNumber();
            if (n != null && n.startsWith(prefix) && n.length() > prefix.length()
                    && n.substring(prefix.length()).chars().allMatch(Character::isDigit)) {
                last = Math.max(last, Long.parseLong(n.substring(prefix.length())));
            }
        }
        return prefix + (last + 1);
    }

    /** A typed claim number to correct, trimmed; blank is none. */
    private static String correctsKey(String corrects) {
        return corrects == null || corrects.isBlank() ? null : corrects.strip();
    }

    /** Refuses (409) a negative amount unless it names, by number, a SETTLED claim of the same person
     *  it corrects; and refuses a non-negative amount that names one (only a correction corrects). */
    private void requireCorrects(String sheetId, long personId, BigDecimal amount, String corrects) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a negative amount must name the claim it corrects");
        }
        boolean settled = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId).stream()
                .anyMatch(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED);
        if (!settled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "claim " + corrects + " is not a SETTLED claim of this person");
        }
    }

    /** Refuses (409) a claim dated after the person's retirement date. */
    private static void requireNotRetiredOn(Person person, LocalDate date) {
        if (person.isRetiredOn(date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person is retired from " + person.getRetiredFrom());
        }
    }

    /** An audit record for a claim: the amount as the screen shows it, the date as yyyy-mm-dd. */
    private static String entry(String event, String sheetId, String user, Person person, Claim claim) {
        return event + " sheet=" + sheetId + " by=" + user + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate();
    }

    private static BigDecimal scaled(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String note(String note) {
        return note == null ? "" : note.strip();
    }
}
