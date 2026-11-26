package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.LateCharge;
import net.officefloor.hq.app.claim.Rounding;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.history.SheetState;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes statements for the people on a sheet. A statement records the person's due-total at that
 * moment and binds each of their claims that counts to the due it shows then (late charge and floor
 * included), until their next
 * statement; their claims that do not count are left unbound (live again).
 */
@Service
public class StatementService {

    /** A person's statements: how many, and the last one's due-total (none: n/a) and date. */
    public record Summary(Long personId, int count, BigDecimal lastDueTotal, LocalDate lastDate, List<Line> lines) {}

    /** One statement still standing: its date and due-total (none: n/a). */
    public record Line(LocalDate date, BigDecimal dueTotal) {}

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final HistoryService history;
    private final ClaimShareRepository shares;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
                            PersonRepository people, RateRepository rates, SheetService sheets, Audit audit,
                            RollupService rollup, RoleService roles, HistoryService history,
                            ClaimShareRepository shares) {
        this.shares = shares;
        this.history = history;
        this.roles = roles;
        this.statements = statements;
        this.claims = claims;
        this.claimService = claimService;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /** Each person with a statement on the sheet, with their statements summed up. */
    @Transactional(readOnly = true)
    public List<Summary> summaries(String sheetId) {
        sheets.get(sheetId);
        Map<Long, List<Statement>> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new java.util.ArrayList<>()).add(s);
        }
        return byPerson.entrySet().stream().map(e -> {
            Statement last = lastOf(e.getValue()).orElseThrow();
            // Oldest first by the day taken (a statement taken as of an earlier date falls in on the day it
            // was taken); on the same day, in the order taken (those brought over by a merge or a
            // transfer fall in among the person's own by date).
            List<Line> lines = e.getValue().stream()
                    .sorted(java.util.Comparator.comparing(Statement::getTakenOn).thenComparing(Statement::getId))
                    .map(s -> new Line(s.getStatedOn(), s.getDueTotal()))
                    .toList();
            return new Summary(e.getKey(), e.getValue().size(), last.getDueTotal(), last.getStatedOn(), lines);
        }).toList();
    }

    /**
     * The person's last statement among {@code theirs} (in the order taken): their own last one, else
     * the last of those they took in with a merge or a transfer.
     */
    private static java.util.Optional<Statement> lastOf(List<Statement> theirs) {
        Statement lastOwn = null;
        Statement lastInherited = null;
        for (Statement s : theirs) {
            if (s.isInherited()) lastInherited = s; else lastOwn = s;
        }
        return java.util.Optional.ofNullable(lastOwn != null ? lastOwn : lastInherited);
    }

    /**
     * Hands the statements of person {@code fromId} on sheet {@code fromSheetId} to person {@code intoId}
     * on sheet {@code intoSheetId}, as a merge or a transfer does: they count among the receiver's
     * statements, and the receiver's last statement stays theirs (or, having none, becomes the other's).
     */
    @Transactional
    public void handOver(String fromSheetId, Long fromId, String intoSheetId, Long intoId) {
        boolean receiverHas = statements.findFirstBySheetIdAndPersonIdOrderByIdDesc(intoSheetId, intoId).isPresent();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(fromSheetId)) {
            if (s.getPersonId().equals(fromId)) {
                s.inheritBy(intoSheetId, intoId, receiverHas);
            }
        }
        statements.flush();
    }

    /** Whether the person holds a share of a claim, or has a claim of their own shared with someone. */
    private boolean sharesTouch(String sheetId, Long personId) {
        for (ClaimShare share : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            if (personId.equals(share.getPersonId())) return true;
            Long owner = claims.findById(share.getClaimId()).map(Claim::getPersonId).orElse(null);
            if (personId.equals(owner)) return true;
        }
        return false;
    }

    @Transactional
    public Statement take(String sheetId, String user, Long personId) {
        // One change at a time on the sheet, so a claim's status cannot move while it is being bound.
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        LocalDate today = sheets.today(sheetId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFixed = false;
        int counted = 0;
        LocalDate latest = null; // the date of the latest claim that counts: its cap holds the due-total
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId)) {
            if (!claim.countsFor(person, today)) {
                claim.unbind();
                continue;
            }
            if (claim.getSettledDue() != null || (claim.isBound() && claim.getStatedDue() != null)) {
                anyFixed = true;
            }
            // The statement binds the due shown now, late charge and floor included (a figure an
            // earlier statement bound stays as it is).
            BigDecimal due = claimService.due(claim, person);
            claim.bind(due);
            counted++;
            if (latest == null || claim.getDate().isAfter(latest)) latest = claim.getDate();
            if (due != null) {
                anyFixed = true;
                total = total.add(due);
            }
        }
        // As the screen shows it: n/a when the grade in force today has no rate today and no claim has a figure.
        boolean noRate = rates.inForce(sheetId, person.gradeOn(today), today).isEmpty();
        // Held to the cap on the date of their latest claim that counts less the person's cut total, as the screen shows it.
        Sheet sheet = sheets.get(sheetId);
        BigDecimal dueTotal = sheet.capped(noRate && !anyFixed ? null : total,
                rollup.cutTotals(sheetId, sheet).get(personId), latest);
        claims.flush();
        if (sharesTouch(sheetId, personId)) {
            // A share of a claim moves part of its due between people: the due-total is the one the
            // screen shows, the person's parts of shared claims (given or held) included.
            RollupService.Figures shown = rollup.snapshot(sheetId).people().get(personId);
            if (shown != null) {
                dueTotal = "n/a".equals(shown.dueTotal()) ? null : new BigDecimal(shown.dueTotal());
            }
        }
        Statement statement = statements.saveAndFlush(
                new Statement(sheetId, personId, dueTotal, today, user.strip()));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted);
        rollup.recordChanges(sheetId, user, before);
        return statement;
    }

    /**
     * Takes the person's statement as of {@code asOf}, a date on or before the sheet's today. It binds
     * the person's claims that counted at the end of that date to their figures as they stood then
     * (the changes made while the sheet's today was on or before it count, later ones do not), with
     * that date standing in for the sheet's today in every figure; every other claim of theirs is left
     * unbound. The statement is dated {@code asOf} and records that day's due-total. Refused (409) for
     * a date after the sheet's today, or one when the person was not on the sheet yet.
     */
    @Transactional
    public Statement takeAsOf(String sheetId, String user, Long personId, LocalDate asOf) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        LocalDate today = sheets.today(sheetId);
        if (today != null && asOf.isAfter(today)) {
            throw new StatementDateException("A statement cannot be taken as of " + asOf
                    + ": it is after the sheet's today (" + today + ")");
        }
        SheetState state = history.asOf(sheetId, asOf);
        Person then = state.person(personId)
                .orElseThrow(() -> new StatementDateException(person.getName() + " was not on the sheet on " + asOf))
                .toPerson(sheetId);
        Sheet sheetThen = state.toSheet(sheetId, asOf);
        Map<Long, Claim> claimsThen = new LinkedHashMap<>();
        state.claims().stream()
                .filter(c -> personId.equals(c.personId()))
                .forEach(c -> claimsThen.put(c.id(), c.toClaim(sheetId)));
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFixed = false;
        int counted = 0;
        LocalDate latest = null; // the date of the latest claim that counts: its cap holds the due-total
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId)) {
            Claim was = claimsThen.get(claim.getId());
            if (was == null || !was.countsFor(then, asOf)) {
                claim.unbind();
                continue;
            }
            BigDecimal figure = figureThen(was, then, sheetThen, state, claimsThen);
            if (was.getSettledDue() != null || (was.isBound() && was.getStatedDue() != null)) {
                anyFixed = true;
            }
            BigDecimal due = LateCharge.withCharge(was, figure, sheetThen, then.gradeOn(was.getDate()));
            claim.bind(due);
            counted++;
            if (latest == null || was.getDate().isAfter(latest)) latest = was.getDate();
            if (due != null) {
                anyFixed = true;
                total = total.add(due);
            }
        }
        boolean noRate = state.rateInForce(then.gradeOn(asOf), asOf).isEmpty();
        // Held to the cap then (on the date of their latest claim that counted) less the person's cut total (the pools as they stand).
        BigDecimal dueTotal = sheetThen.capped(noRate && !anyFixed ? null : total,
                rollup.cutTotals(sheetId, sheetThen).get(personId), latest);
        claims.flush();
        Statement statement = statements.saveAndFlush(
                new Statement(sheetId, personId, dueTotal, asOf, today, user.strip()));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted
                + " asof=" + asOf);
        rollup.recordChanges(sheetId, user, before);
        return statement;
    }

    /**
     * A claim's figure as it stood: its settled figure, else the one a statement bound it to, else its
     * rate figure at the grade and rate in force on its date as they stood. None when it had none.
     */
    private static BigDecimal figureThen(Claim claim, Person person, Sheet sheet, SheetState state,
                                         Map<Long, Claim> claimsThen) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isBound()) {
            return claim.getStatedDue();
        }
        LocalDate roundsOn = claim.getDate();
        if (claim.isCorrection() && claim.getCorrects() != null) {
            roundsOn = claimsThen.values().stream()
                    .filter(c -> claim.getCorrects().equals(c.getNumber()))
                    .map(Claim::getDate)
                    .findFirst()
                    .orElse(claim.getDate());
        }
        java.math.RoundingMode mode = Rounding.modeFor(sheet, roundsOn);
        return state.rateForClaim(person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(pct -> Rounding.due(claim.getAmount(), pct, mode))
                .orElse(null);
    }

    /**
     * A steward cancels the person's last statement: the claims it bound are live again (a figure
     * bound by an earlier statement is not restored), and the statement is removed. Refused (403) to
     * anyone but a steward, and (409) when the person has no statement.
     */
    @Transactional
    public void cancelLast(String sheetId, String user, Long personId) {
        sheets.lock(sheetId);
        String name = user.strip();
        if (roles.roleOf(sheetId, name) != Role.STEWARD) {
            throw new PermissionDeniedException(name + " is not a steward: only a steward may cancel a statement");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        Statement last = lastOf(statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(personId)).toList())
                .orElseThrow(() -> new NoStatementException(person.getName() + " has no statement to cancel"));
        // Only the last statement binds claims: each statement rebinds or frees every claim of the person.
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId)) {
            if (claim.isStated()) {
                claim.unbind();
            }
        }
        claims.flush();
        statements.delete(last);
        statements.flush();
        audit.recordOnCommit("STATEMENT_CANCELLED sheet=" + sheetId + " by=" + name
                + " name=" + person.getName()
                + " due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.recordChanges(sheetId, user, before);
    }
}
