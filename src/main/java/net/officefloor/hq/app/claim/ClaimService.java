package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateService rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodService periods;
    private final RoleService roles;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateService rates, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, RoleService roles) {
        this.roles = roles;
        this.periods = periods;
        this.rollup = rollup;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Every claim on a sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim (not a correction) to a person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String by) {
        return add(sheetId, personId, amount, date, note, null, by);
    }

    /**
     * Add a claim to a person; a missing date takes the sheet's today. A negative amount is a correction:
     * it must name, by number, a SETTLED claim of the same person ({@code corrects}); else it is refused.
     */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = date != null ? date : sheets.today(sheetId);
        periods.requireOpenOn(sheetId, on);
        requireNotAfterRetirement(person, on);
        requireCorrects(sheetId, personId, amount, corrects);
        Claim claim = new Claim(sheetId, personId, amount, on, note);
        claim.setCorrects(corrects);
        Claim saved = claims.saveAndFlush(claim);
        audit.change("CLAIM_ADDED", sheetId, by, "person", person.getName(),
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), "date", on);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Change a DRAFT claim's amount, date and note; a missing date takes the sheet's today. A claim
     * that is no longer a draft cannot be edited (409): to change an open claim, void it and add a new one.
     */
    @Transactional
    public Claim edit(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String corrects,
            String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited; only a DRAFT can");
        }
        LocalDate on = date != null ? date : sheets.today(sheetId);
        periods.requireOpenOn(sheetId, claim.getDate());
        periods.requireOpenOn(sheetId, on);
        requireNotAfterRetirement(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person")), on);
        requireCorrects(sheetId, claim.getPersonId(), amount, corrects);
        claim.setAmount(amount);
        claim.setCorrects(corrects);
        claim.setDate(on);
        claim.setNote(note);
        Claim saved = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        auditClaim("CLAIM_EDITED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Move a claim to a new status (OPEN, SETTLED or VOID); a move the claim's status does not allow
     * is refused (409) and changes nothing.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDate());
        if (!claim.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        if (next == ClaimStatus.SETTLED && by.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot settle it");
        }
        // the number the claim has: given when it is opened, and kept when it is voided (never reused)
        // (within its period when period numbering is in force)
        String number = next == ClaimStatus.OPEN ? nextNumber(sheetId, claim.getDate()) : claim.getNumber();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // the due the claim has now, while still OPEN (so with its late charge)
        BigDecimal due = next == ClaimStatus.SETTLED ? dueNow(sheetId, person, claim) : null;
        if (next == ClaimStatus.SETTLED) {
            requireWithinClerkLimit(sheetId, by, due);
        }
        claim.setStatus(next);
        claim.setNumber(number);
        if (next == ClaimStatus.OPEN) {
            claim.setOpenedBy(by);
        }
        if (next == ClaimStatus.SETTLED) {
            // settling fixes the due the claim has now: the figure its statement bound, else the one at
            // the rate in force on its date, with its late charge frozen in; with no figure it stays live
            claim.setSettledDue(due);
        }
        Claim saved = claims.saveAndFlush(claim);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException("no move back to DRAFT");
        };
        if (next == ClaimStatus.SETTLED) {
            String shown = claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString();
            audit.change(event, sheetId, by, "person", person.getName(),
                    "amount", claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    "date", claim.getDate(), "number", number, "due", shown);
        } else {
            auditClaim(event, sheetId, by, person, claim, number);
        }
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * The due a claim has now: the figure its statement bound, else the one at the rate in force on
     * its date, with its late charge on top; none (n/a) when there is no figure.
     */
    private BigDecimal dueNow(String sheetId, Person person, Claim claim) {
        RoundingMode rounding = rollup.late(sheetId).rounding(rollup.roundOn(sheetId, claim));
        BigDecimal base = claim.isStated() ? claim.getStatedDue()
                : rates.dueOn(sheetId, person.gradeOn(claim.getDate()), claim.getAmount(), claim.getDate(), rounding);
        if (claim.isCorrection()) {
            return base; // a correction has no late charge
        }
        return rollup.late(sheetId).withCharge(claim, base);
    }

    /**
     * A clerk settles a claim only when its due is at or below the sheet's clerk limit (409 otherwise);
     * a due of n/a is within any limit, no limit allows any due, and a steward settles anything.
     */
    private void requireWithinClerkLimit(String sheetId, String by, BigDecimal due) {
        BigDecimal limit = sheets.clerkLimit(sheetId);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return;
        }
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a clerk cannot settle a claim whose due is above the clerk limit of " + limit.toPlainString());
        }
    }

    /**
     * A negative amount (a correction) must name, by number, a SETTLED claim of the same person; a
     * claim that is not a correction names none. Anything else is refused (409).
     */
    private void requireCorrects(String sheetId, Long personId, BigDecimal amount, String corrects) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a negative amount must name the settled claim it corrects");
        }
        boolean settled = claims.findBySheetIdAndPersonIdAndNumber(sheetId, personId, corrects)
                .filter(c -> c.getStatus() == ClaimStatus.SETTLED).isPresent();
        if (!settled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "claim " + corrects + " is not a settled claim of this person");
        }
    }

    /**
     * The number an opened claim takes: the next sheet-wide one, or, while period numbering is in force
     * (its from-date set and the sheet's today on or after it), the next in the claim's period
     * ({@code <period name>-<n>}), or for a claim in no period the next of its own sequence ({@code X-<n>}).
     */
    private String nextNumber(String sheetId, LocalDate claimDate) {
        if (!sheets.periodNumberingInForce(sheetId)) {
            return Long.toString(sheets.nextClaimNumber(sheetId));
        }
        return periods.periodOn(sheetId, claimDate)
                .map(p -> p.getName() + "-" + sheets.nextSequenceNumber(sheetId, "period:" + p.getId()))
                .orElseGet(() -> "X-" + sheets.nextSequenceNumber(sheetId, "none"));
    }

    /** A claim dated after its person's retirement date is refused (409). */
    private static void requireNotAfterRetirement(Person person, LocalDate on) {
        if (person.getRetiredFrom() != null && on.isAfter(person.getRetiredFrom())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is dated after " + person.getName() + " retired");
        }
    }

    /** Record a change to a claim; a claim with a number carries number= at the end of the line. */
    private void auditClaim(String event, String sheetId, String by, Person person, Claim claim, String number) {
        String amount = claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        if (number == null) {
            audit.change(event, sheetId, by, "person", person.getName(), "amount", amount, "date", claim.getDate());
        } else {
            audit.change(event, sheetId, by, "person", person.getName(), "amount", amount, "date", claim.getDate(),
                    "number", number);
        }
    }
}
