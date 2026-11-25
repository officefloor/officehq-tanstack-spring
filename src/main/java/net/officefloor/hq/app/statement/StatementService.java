package net.officefloor.hq.app.statement;

import net.officefloor.hq.app.pool.PoolCuts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLog;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateLog;
import net.officefloor.hq.app.rate.RateLogRepository;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatementService {

    private final StatementRepository statements;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final RateChain rateChain;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final StatementBindingRepository bindings;
    private final RateLogRepository rateLog;
    private final ClaimLogRepository claimLog;
    private final PoolCuts poolCuts;
    private final ClaimShareRepository shares;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            RateRepository rates, RateChain rateChain, SheetService sheets, Audit audit, RollupService rollup, RoleService roles,
            StatementBindingRepository bindings, RateLogRepository rateLog, ClaimLogRepository claimLog,
            PoolCuts poolCuts, ClaimShareRepository shares) {
        this.poolCuts = poolCuts;
        this.shares = shares;
        this.roles = roles;
        this.bindings = bindings;
        this.rateLog = rateLog;
        this.claimLog = claimLog;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.rateChain = rateChain;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /**
     * Takes a statement for the person: records their due-total now, binds each of their counting
     * claims to the figure it has now, and unbinds each of their claims that does not count.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId, LocalDate asOf) {
        Sheet sheet = sheets.load(sheetId, user);
        LocalDate today = sheet.getToday();
        // Locked until the transaction ends, so two statements for the person do not interleave.
        Person person = people.findForUpdate(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (asOf != null) {
            if (asOf.isAfter(today)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a statement is never taken as of a date after today");
            }
            if (!person.addedBy(asOf)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the person was not on the sheet then");
            }
            return takeAsOf(sheet, user, person, asOf);
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> own = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        Map<Long, List<ClaimShare>> sharesByClaim = new LinkedHashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            sharesByClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFigure = false;
        int count = 0;
        LocalDate capDate = null;
        for (Claim claim : own) {
            // A retired (from the retirement date) person's OPEN and PENDING claims count in no total, so the statement neither counts nor binds them.
            // A deferred claim counts in no total either, and is left unbound (a claim bound now is not
            // deferred: the statement binds it again).
            if (!person.countsLive(claim, today) || claim.isDeferredOn(today)) {
                claim.setStated(false);
                claim.setStatedDue(null);
                continue;
            }
            if (claim.getStatus().counts() && (capDate == null || claim.getDate().isAfter(capDate))) {
                capDate = claim.getDate();
            }
            RoundingMode rounding = sheet.roundingFor(Claim.roundingDate(claim, own));
            Optional<BigDecimal> figure = figure(sheetId, person, claim, rounding);
            if (figure.isPresent()) {
                anyFigure = true;
            }
            // The statement binds the due as shown, late charge and floor included: a claim already bound
            // keeps the due it was bound to. A settled claim's due stays frozen.
            Optional<BigDecimal> due = figure.map(f -> claim.getSettledDue() != null || claim.isStated() ? f
                    : sheet.liveDue(f, claim.getDate(),
                            sheet.lateFrom(person.gradeOn(claim.getDate()), claim.getDate(), claim.getDueBy()), claim.bearsLateCharge(),
                            claim.isCorrection(), rounding));
            total = total.add(due.orElse(BigDecimal.ZERO));
            // As on screen: the holders' parts of the claim count in their totals instead of this person's.
            if (due.isPresent() && claim.getStatus().counts()) {
                for (ClaimShare s : sharesByClaim.getOrDefault(claim.getId(), List.of())) {
                    total = total.subtract(partOf(sheetId, s, claim, due.get(), rounding).orElse(BigDecimal.ZERO));
                }
            }
            claim.setStated(true);
            claim.setStatedDue(due.orElse(null));
            count++;
        }
        // As on screen: the person's parts of the counted claims of others they hold a share of.
        boolean anyHeld = false;
        for (Map.Entry<Long, List<ClaimShare>> e : sharesByClaim.entrySet()) {
            for (ClaimShare s : e.getValue()) {
                if (!s.getPersonId().equals(personId)) {
                    continue;
                }
                Optional<Claim> held = claims.findById(e.getKey());
                if (held.isEmpty() || held.get().getPersonId().equals(personId) || !held.get().getStatus().counts()) {
                    continue;
                }
                Claim claim = held.get();
                Optional<Person> owner = people.findByIdAndSheetId(claim.getPersonId(), sheetId);
                if (owner.isEmpty() || !owner.get().countsLive(claim, today) || claim.isDeferredOn(today)) {
                    continue;
                }
                List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId());
                RoundingMode rounding = sheet.roundingFor(Claim.roundingDate(claim, theirs));
                Person o = owner.get();
                Optional<BigDecimal> due = figure(sheetId, o, claim, rounding).map(f -> claim.getSettledDue() != null || claim.isStated() ? f
                        : sheet.liveDue(f, claim.getDate(),
                                sheet.lateFrom(o.gradeOn(claim.getDate()), claim.getDate(), claim.getDueBy()), claim.bearsLateCharge(),
                                claim.isCorrection(), rounding));
                Optional<BigDecimal> part = due.flatMap(d -> partOf(sheetId, s, claim, d, rounding));
                if (part.isPresent()) {
                    anyHeld = true;
                    total = total.add(part.get());
                }
            }
        }
        // As on screen: n/a when the grade in force today has no rate today, unless a counted claim has a figure.
        BigDecimal dueTotal = anyFigure || anyHeld || rateChain.inForce(sheetId, person.gradeOn(today), today).isPresent()
                ? sheet.capped(total, poolCuts.cutTotals(sheet).get(person.getId()), capDate) : null;
        claims.saveAllAndFlush(own);
        bind(sheetId, person, today, own);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, today, dueTotal, count, user));
        audit.recordChange("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString()) + " claims=" + count);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /**
     * A steward cancels the person's last statement: the claims it bound are live again (a figure bound by
     * an earlier statement is not restored), and the person's row shows the statement before it, if any.
     * Refuses (409) anyone but a steward, and a person with no statement.
     */
    @Transactional
    public void cancelLast(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may cancel a statement");
        }
        Person person = people.findForUpdate(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Statement last = statements.findLast(sheetId, personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the person has no statement"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        // Each statement rebinds or unbinds every claim of its person, so the claims bound now are the ones
        // the last statement bound.
        List<Claim> own = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        for (Claim claim : own) {
            claim.setStated(false);
            claim.setStatedDue(null);
        }
        claims.saveAllAndFlush(own);
        bind(sheetId, person, sheets.today(sheetId, user), own);
        statements.delete(last);
        statements.flush();
        audit.recordChange("STATEMENT_CANCELLED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.recordMoves(sheetId, user, before);
    }

    /**
     * Takes a statement for the person as of a date on or before the sheet's today: their claims that
     * counted at the end of that date are bound to their figures as they stood then (only the changes
     * made while the sheet's today was on or before it count, and the date stands in for the sheet's
     * today in every figure), and every other claim of theirs is unbound. The statement shows that date
     * and that day's due-total.
     */
    private Statement takeAsOf(Sheet sheet, String user, Person person, LocalDate asOf) {
        String sheetId = sheet.getId();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Sheet then = sheet.asOf(asOf);
        List<Rate> ratesThen = rateChain.withAncestors(sheetId, ratesAsOf(sheetId, asOf));
        // Each claim's last log line made by the end of the date: its status then (none: not yet made).
        Map<Long, ClaimLog> statusThen = new HashMap<>();
        for (ClaimLog l : claimLog.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getChangedOn().isAfter(asOf)) {
                statusThen.put(l.getClaimId(), l);
            }
        }
        // The claims bound then, by the last binding made by the end of the date.
        Map<Long, BigDecimal> boundThen = new HashMap<>();
        bindings.findFirstBySheetIdAndPersonIdAndRecordedOnLessThanEqualOrderByIdDesc(sheetId, person.getId(), asOf)
                .ifPresent(b -> b.getBound().forEach(c -> boundThen.put(c.getClaimId(), c.getStatedDue())));
        List<Claim> own = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, person.getId());
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFigure = false;
        int count = 0;
        LocalDate capDate = null;
        for (Claim claim : own) {
            ClaimLog line = statusThen.get(claim.getId());
            ClaimStatus status = line == null ? null : line.getStatus();
            boolean bound = status != null && boundThen.containsKey(claim.getId());
            boolean held = status != null && status.isOpen() && !bound
                    && person.hasRetiredBy(asOf, true);
            // A claim bound then was not deferred then: a deferral takes effect only once the binding ends.
            boolean deferred = !bound && status != null && status.counts() && claim.getDeferredUntil() != null
                    && claim.getDeferredOn() != null && !claim.getDeferredOn().isAfter(asOf)
                    && asOf.isBefore(claim.getDeferredUntil());
            if (status == null || !status.counts() || held || deferred) {
                claim.setStated(false);
                claim.setStatedDue(null);
                continue;
            }
            if (capDate == null || claim.getDate().isAfter(capDate)) {
                capDate = claim.getDate();
            }
            RoundingMode rounding = then.roundingFor(Claim.roundingDate(claim, own));
            BigDecimal figure;
            if (status == ClaimStatus.SETTLED) {
                // The due fixed when it was settled.
                figure = line.getDue();
            } else if (bound) {
                figure = boundThen.get(claim.getId());
            } else {
                BigDecimal pct = RollupService.rateOn(ratesThen, person.gradeOn(claim.getDate(), asOf), claim.getDate(),
                        claim.getAddedSeq());
                figure = pct == null ? null : Sheet.rateFigure(claim.getAmount(), pct, rounding);
            }
            if (figure != null) {
                anyFigure = true;
                // Bound then: the due it was bound to, late charge included; otherwise the due as shown then.
                figure = status == ClaimStatus.SETTLED || bound ? figure
                        : then.liveDue(figure, claim.getDate(),
                                then.lateFrom(person.gradeOn(claim.getDate(), asOf), claim.getDate(), claim.getDueBy()), status.isOpen() && !claim.isWaived(),
                                claim.isCorrection(), rounding);
                total = total.add(figure);
            }
            claim.setStated(true);
            claim.setStatedDue(figure);
            count++;
        }
        BigDecimal dueTotal = anyFigure || RollupService.rateOn(ratesThen, person.gradeOn(asOf, asOf), asOf) != null
                ? then.capped(total, poolCuts.cutTotals(then).get(person.getId()), capDate) : null;
        claims.saveAllAndFlush(own);
        bind(sheetId, person, sheet.getToday(), own);
        Statement saved = statements.saveAndFlush(
                new Statement(sheetId, person.getId(), asOf, dueTotal, count, user));
        audit.recordChange("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString()) + " claims=" + count
                + " asof=" + asOf);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** The sheet's rates as they stood at the end of the date: for each grade and from-date, the last
     *  one set by then. Detached, never saved. */
    private List<Rate> ratesAsOf(String sheetId, LocalDate asOf) {
        List<RateLog> set = rateLog.findBySheetIdOrderByIdAsc(sheetId);
        if (set.isEmpty()) {
            // Rates set before they were logged count on every date.
            return rates.findBySheetIdOrdered(sheetId);
        }
        Map<String, Rate> byKey = new LinkedHashMap<>();
        for (RateLog l : set) {
            if (l.getRecordedOn().isAfter(asOf)) {
                continue;
            }
            Rate rate = new Rate(sheetId, l.getGrade(), l.getFromDate(), l.getPct());
            rate.setToDate(l.getToDate());
            rate.setForwardAfter(l.getForwardAfter());
            String key = l.getGrade() + "|" + l.getFromDate();
            Rate replaced = byKey.get(key);
            if (l.isWithdrawn()) {
                // A withdrawal: the version before the newest applies again, or the rate is gone.
                if (l.isRemoved()) {
                    byKey.remove(key);
                } else {
                    List<Rate> earlier = replaced == null || replaced.getEarlier().isEmpty()
                            ? List.of() : replaced.getEarlier().subList(1, replaced.getEarlier().size());
                    byKey.put(key, rate.withEarlier(earlier));
                }
                continue;
            }
            if (rate.getForwardAfter() != null && replaced != null) {
                // A forward-only setting: the claims already there keep the versions before it.
                List<Rate> earlier = new ArrayList<>();
                earlier.add(replaced.withEarlier(List.of()));
                earlier.addAll(replaced.getEarlier());
                rate = rate.withEarlier(earlier);
            }
            byKey.put(key, rate);
        }
        return new ArrayList<>(byKey.values());
    }

    /** Records which of the person's claims are bound now (each to its figure), on the sheet's today. */
    private void bind(String sheetId, Person person, LocalDate today, List<Claim> own) {
        List<StatementBinding.Bound> bound = new ArrayList<>();
        for (Claim claim : own) {
            if (claim.isStated()) {
                bound.add(new StatementBinding.Bound(claim.getId(), claim.getStatedDue()));
            }
        }
        bindings.saveAndFlush(new StatementBinding(sheetId, person.getId(), today, bound));
    }

    /** A claim's figure now: fixed when settled, the bound due when stated, else live at its grade's rate in
     *  force on its date (empty: n/a). */
    /** A holder's part of a claim with this due, as on screen: of the frozen due when settled, else at
     *  the rate of the holder's own grade in force on the claim's date (empty: their grade has no rate,
     *  so the part is 0.00 and does not count as held). */
    private Optional<BigDecimal> partOf(String sheetId, ClaimShare s, Claim claim, BigDecimal due,
            RoundingMode rounding) {
        if (claim.getSettledDue() != null) {
            return Optional.of(s.partOf(due));
        }
        return people.findByIdAndSheetId(s.getPersonId(), sheetId)
                .flatMap(h -> rateChain.inForce(sheetId, h.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq()))
                .map(pct -> s.partAt(claim.getAmount(), pct, rounding));
    }

    private Optional<BigDecimal> figure(String sheetId, Person person, Claim claim,
            RoundingMode rounding) {
        if (claim.getSettledDue() != null) {
            return Optional.of(claim.getSettledDue());
        }
        if (claim.isStated()) {
            return Optional.ofNullable(claim.getStatedDue());
        }
        return rateChain.inForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(pct -> Sheet.rateFigure(claim.getAmount(), pct, rounding));
    }
}
