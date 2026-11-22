package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    /** Each person's claimed and the sheet's claimed-total. */
    public record Summary(Map<Long, BigDecimal> claimed, BigDecimal total) {
    }

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RateService rates;
    private final PeriodService periods;
    private final AccessService access;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets, Audit audit,
            RateService rates, PeriodService periods, AccessService access) {
        this.access = access;
        this.periods = periods;
        this.rates = rates;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return claims.findBySheetIdOrderByIdDesc(sheet);
    }

    /** The statuses whose claims count toward claimed and what is due. */
    private static final List<ClaimStatus> COUNTED = Arrays.stream(ClaimStatus.values()).filter(ClaimStatus::counts)
            .toList();

    /** Each person's claimed (sum of their OPEN and SETTLED claims' amounts, an OPEN claim only while they are not on hold) and everyone's claimed added up. */
    @Transactional(readOnly = true)
    public Summary summary(String sheet) {
        sheets.today(sheet);
        Map<Long, BigDecimal> claimed = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Object[] row : claims.claimedByPerson(sheet, COUNTED)) {
            BigDecimal sum = ((BigDecimal) row[1]).setScale(2);
            claimed.put((Long) row[0], sum);
            total = total.add(sum);
        }
        return new Summary(claimed, total);
    }

    /** Adds a claim to the person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheet, String user, Long personId, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        Person person = requirePerson(sheet, personId);
        requireCorrection(sheet, personId, amount, corrects);
        LocalDate on = date != null ? date : sheets.today(sheet);
        person.requireClaimable(on);
        periods.requireOpen(sheet, on);
        Claim claim = claims.saveAndFlush(new Claim(sheet, personId, amount, on, note, corrects));
        record("CLAIM_ADDED", sheet, user, person, claim);
        return claim;
    }

    /** Changes a DRAFT claim's amount, date and note; a missing date takes the sheet's today. Any other
     *  claim is refused: an open claim is changed by voiding it and adding a new one. */
    @Transactional
    public Claim update(String sheet, String user, Long personId, Long id, BigDecimal amount, LocalDate date,
            String note, String corrects) {
        Claim claim = claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        LocalDate on = date != null ? date : sheets.today(sheet);
        periods.requireOpen(sheet, claim.getDate());
        periods.requireOpen(sheet, on);
        Person person = requirePerson(sheet, personId);
        person.requireClaimable(on);
        requireCorrection(sheet, personId, amount, corrects);
        claim.update(amount, on, note, corrects);
        claims.flush();
        record("CLAIM_EDITED", sheet, user, person, claim);
        return claim;
    }

    /** Moves a claim to the next status, writing CLAIM_OPENED, CLAIM_SETTLED or CLAIM_VOIDED. */
    @Transactional
    public Claim changeStatus(String sheet, String user, Long personId, Long id, ClaimStatus next) {
        Claim claim = claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
        if (next == ClaimStatus.SETTLED && claim.getOpenedBy() != null && claim.getOpenedBy().equals(user.strip())) {
            throw new ClaimFourEyesException(id, claim.getOpenedBy());
        }
        periods.requireOpen(sheet, claim.getDate());
        Person person = requirePerson(sheet, personId);
        BigDecimal shownDue = null;
        if (next == ClaimStatus.SETTLED) {
            // The claim's due as shown: a stated claim keeps its stated figure, else today's rates
            // (floored), plus its late charge while it is overdue. Settling freezes it all in. A
            // correction has neither floor nor late charge. Rounding follows the policy date by the
            // claim's date (a correction's by the date of the claim it corrects).
            LocalDate roundsBy = claim.getCorrects() == null ? claim.getDate()
                    : claims.findBySheetIdAndPersonId(sheet, personId).stream()
                            .filter(c -> claim.getCorrects().equals(c.getNumber())).map(Claim::getDate)
                            .findFirst().orElse(claim.getDate());
            RoundingMode mode = DueService.rounding(roundsBy, sheets.policyDate(sheet));
            BigDecimal live = DueService.due(claim.getAmount(),
                    rates.rates(sheet).on(person.gradeOn(claim.getDate()), claim.getDate()), mode);
            BigDecimal figure = claim.isStated() ? claim.getStatedDue()
                    : claim.isCorrection() ? live : DueService.floored(live, sheets.floor(sheet));
            shownDue = claim.getStatus() == ClaimStatus.OPEN && !claim.isCorrection()
                    ? DueService.withLateCharge(figure, sheets.latePct(sheet),
                            claim.getDate().plusDays(sheets.terms(sheet)), sheets.today(sheet), mode)
                    : figure;
            access.requireMaySettle(sheet, user, id, shownDue);
        }
        claim.changeStatus(next);
        switch (next) {
            case OPEN -> {
                if (sheets.numbersByPeriod(sheet)) {
                    // Numbered within its period (or X when in none), counting from 1 in each; the
                    // sheet's row stays locked so claims opened at once get different numbers.
                    sheets.lock(sheet);
                    Period period = PeriodService.of(periods.list(sheet), claim.getDate());
                    String series = period == null ? "X" : "P" + period.getId();
                    Integer last = claims.lastInSeries(sheet, series);
                    claim.number(series, period == null ? "X" : period.getName(), last == null ? 1 : last + 1);
                } else {
                    claim.number(sheets.nextClaimNumber(sheet));
                }
                claim.openedBy(user.strip());
            }
            case SETTLED -> claim.settledDue(shownDue);
            default -> {
            }
        }
        claims.flush();
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException();
        };
        String extra = next == ClaimStatus.SETTLED
                ? " due=" + (claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString())
                : "";
        record(event, sheet, user, person, claim, claim.getNumber(), extra);
        return claim;
    }

    /** A negative amount must name, by number, a SETTLED claim of the same person; only a negative amount may name one. */
    private void requireCorrection(String sheet, Long personId, BigDecimal amount, String corrects) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ClaimCorrectionException("Only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null
                || !claims.existsBySheetIdAndPersonIdAndNumberAndStatus(sheet, personId, corrects, ClaimStatus.SETTLED)) {
            throw new ClaimCorrectionException("A negative amount must name a settled claim of the same person");
        }
    }

    private void record(String event, String sheet, String user, Person person, Claim claim) {
        record(event, sheet, user, person, claim, claim.getNumber(), "");
    }

    /** Writes the claim's audit line, ending with number=<number> when the claim has (or had) one. */
    private void record(String event, String sheet, String user, Person person, Claim claim, String number,
            String extra) {
        audit.recordOnCommit(event + " sheet=" + sheet + " by=" + user.strip() + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate()
                + (number != null ? " number=" + number : "") + extra);
    }

    private Person requirePerson(String sheet, Long personId) {
        return people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
    }
}
