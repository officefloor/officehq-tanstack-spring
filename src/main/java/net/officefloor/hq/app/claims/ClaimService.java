package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.periods.Period;
import net.officefloor.hq.app.periods.PeriodService;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimFigures figures;
    private final Rollup rollup;
    private final PeriodService periods;
    private final SettingService settings;
    private final ApplicationEventPublisher events;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets,
                        ClaimFigures figures, Rollup rollup, PeriodService periods, SettingService settings,
                        ApplicationEventPublisher events) {
        this.settings = settings;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.figures = figures;
        this.rollup = rollup;
        this.events = events;
    }

    /** Every claim on the sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim to a person on the sheet; a blank date takes the sheet's today. Refused (409, nothing written) when
     *  dated inside a closed period, or after the person's retirement date. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, String date, String note,
                     String corrects) {
        sheets.load(sheetId, user);
        LocalDate on = dateOr(sheetId, date);
        periods.requireOpen(sheetId, on);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, personId);
        requireNotRetired(person, on);
        String correctsNumber = correctsOf(sheetId, personId, amount, corrects);
        Claim claim = new Claim(sheetId, personId, amount, on, noteOf(note));
        claim.setCorrects(correctsNumber);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.added(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Change a DRAFT claim's amount, date and note; a blank date takes the sheet's today. Refused (409, nothing
     *  written) when the claim is not a DRAFT — an open claim is changed by voiding it and adding a new one — or is
     *  dated, or would be moved, inside a closed period. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, String date, String note,
                        String corrects) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be edited");
        }
        LocalDate on = dateOr(sheetId, date);
        periods.requireOpen(sheetId, claim.getDate());
        periods.requireOpen(sheetId, on);
        requireNotRetired(personOf(sheetId, claim.getPersonId()), on);
        String correctsNumber = correctsOf(sheetId, claim.getPersonId(), amount, corrects);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setAmount(amount);
        claim.setDate(on);
        claim.setNote(noteOf(note));
        claim.setCorrects(correctsNumber);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.edited(user, personOf(sheetId, saved.getPersonId()).getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Move a claim to {@code next}; refused (409, nothing written) when its status does not allow it, and
     *  (403, nothing written) when the user settling it is the one who opened it, and (409) when it is dated inside a
     *  closed period, and (403, nothing written) when a clerk settles a claim whose due is above the sheet's clerk
     *  limit (a due of n/a is within any limit; a steward settles anything). */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus next) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpen(sheetId, claim.getDate());
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // four eyes: whoever opened a claim cannot also settle it
        if (next == ClaimStatus.SETTLED && user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the user who opened a claim cannot settle it");
        }
        if (next == ClaimStatus.SETTLED) requireWithinLimit(sheetId, user, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        // a claim keeps its number once opened, voided too; a number is never given out again
        if (next == ClaimStatus.OPEN) {
            number(sheetId, claim);
            claim.setOpenedBy(user);
        }
        Person person = personOf(sheetId, claim.getPersonId());
        // settling fixes the due at its figure now, its late charge frozen in (worked out while still OPEN); later
        // rate, grade, late percent or today changes do not alter it
        BigDecimal settledDue = next == ClaimStatus.SETTLED ? figureOf(sheetId, person, claim) : null;
        claim.setStatus(next);
        if (next == ClaimStatus.SETTLED) claim.setSettledDue(settledDue);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.statusChanged(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Give a claim being opened its number: within its period (or the X sequence when it is dated in no period)
     *  while the sheet's period-numbering-from setting is a date on or before its today; otherwise the next sheet-wide
     *  number. Taken under the sheet row's lock, so no number is given twice. */
    private void number(String sheetId, Claim claim) {
        LocalDate from = settings.periodNumberingFrom(sheetId).orElse(null);
        if (from == null || sheets.today(sheetId).isBefore(from)) {
            claim.numberSheetWide(sheets.nextClaimNumber(sheetId));
            return;
        }
        sheets.lock(sheetId);
        Period period = periods.containing(sheetId, claim.getDate()).orElse(null);
        String seq = period == null ? "X" : "P" + period.getId();
        String prefix = period == null ? "X" : period.getName();
        Integer last = claims.lastInSequence(sheetId, seq);
        int n = last == null ? 1 : last + 1;
        claim.numberInSequence(seq, n, prefix + "-" + n);
    }

    /** The figure a claim shows and totals: the due fixed when it was settled; otherwise the figure its person's latest
     *  statement bound it to; otherwise its live due. Null when that figure is n/a. */
    public BigDecimal figureOf(String sheetId, Person person, Claim claim) {
        return figures.figureOf(sheetId, person, claim);
    }

    /** The figure under a claim's due, which a statement binds: its due without its late charge. */
    public BigDecimal boundFigureOf(String sheetId, Person person, Claim claim) {
        return figures.boundFigureOf(sheetId, person, claim);
    }

    /** Refused (403) when a clerk would settle a claim whose due is above the sheet's clerk limit. */
    private void requireWithinLimit(String sheetId, String user, Claim claim) {
        if (settings.roleOf(sheetId, user) == Role.STEWARD) return;
        BigDecimal limit = settings.clerkLimit(sheetId).orElse(null);
        if (limit == null) return;
        BigDecimal due = figureOf(sheetId, personOf(sheetId, claim.getPersonId()), claim);
        if (due != null && due.compareTo(limit) > 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the claim's due is above the clerk limit");
        }
    }

    /** Whether a claim's figure is fixed — by settling or by a statement — rather than live. */
    public static boolean fixed(Claim claim) {
        return claim.getSettledDue() != null || claim.isStated();
    }

    /** Whether a claim keeps a fixed figure that is not n/a — settled at one, or bound to one by a statement. */
    public static boolean keepsFigure(Claim claim) {
        return claim.getSettledDue() != null || (claim.isStated() && claim.getStatedDue() != null);
    }

    /** The number a claim of {@code amount} corrects: for a correction (a negative amount), {@code corrects}, which must
     *  be the number of a SETTLED claim of the same person — refused (409, nothing written) otherwise; for any other
     *  claim none (null), whatever was given. */
    private String correctsOf(String sheetId, long personId, BigDecimal amount, String corrects) {
        if (amount.signum() >= 0) return null;
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a correction must name the claim it corrects");
        }
        boolean settled = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId).stream()
                .anyMatch(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED);
        if (!settled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a correction must name a SETTLED claim of the same person");
        }
        return corrects;
    }

    /** Refused (409, nothing written) when the claim would be dated after its person's retirement date. */
    private static void requireNotRetired(Person person, LocalDate on) {
        if (person.retiredBefore(on)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "dated after the person's retirement");
        }
    }

    private Person personOf(String sheetId, long personId) {
        return people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
    }

    private LocalDate dateOr(String sheetId, String date) {
        if (date == null || date.isBlank()) return sheets.today(sheetId);
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }

    private static String noteOf(String note) {
        return note == null ? "" : note.trim();
    }
}
