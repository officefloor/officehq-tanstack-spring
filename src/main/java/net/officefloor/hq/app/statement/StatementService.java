package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Statements: a person's due-total recorded at a moment, binding their counting claims to their figures. */
@Service
public class StatementService {

    /** A person's statements: how many, and the last one (null when none). */
    public record Summary(long personId, int count, Statement last, List<Statement> all) {
        /** The person's statements, oldest first: by date, then in the order taken. */
        public List<Statement> byDate() {
            return all.stream().sorted(java.util.Comparator.comparing(Statement::getStatedOn)
                    .thenComparing(Statement::getId, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                    .toList();
        }
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateService rates;
    private final net.officefloor.hq.app.rate.RateChain rateChain;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final HistoryService history;
    private final net.officefloor.hq.app.pool.PoolViews poolViews;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            RateService rates, SheetService sheets, Audit audit, RollupService rollup, RoleService roles, HistoryService history,
            net.officefloor.hq.app.rate.RateChain rateChain, net.officefloor.hq.app.pool.PoolViews poolViews) {
        this.poolViews = poolViews;
        this.rateChain = rateChain;
        this.history = history;
        this.roles = roles;
        this.rollup = rollup;
        this.statements = statements;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Each person's statement count and last statement, for the people who have one. */
    @Transactional(readOnly = true)
    public List<Summary> summaries(String sheetId) {
        return summarise(statements.findBySheetIdOrderByIdAsc(sheetId));
    }

    /** Each person's statement count and last statement, from statements in the order taken. */
    public static List<Summary> summarise(List<Statement> taken) {
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        for (Statement s : taken) {
            Summary was = byPerson.get(s.getPersonId());
            // An absorbed statement (one that came with a merged person) counts but is not the last,
            // unless the person has no statement of their own.
            Statement last = was == null || !s.isAbsorbed() || was.last().isAbsorbed() ? s : was.last();
            List<Statement> all = new java.util.ArrayList<>(was == null ? List.of() : was.all());
            all.add(s);
            byPerson.put(s.getPersonId(), new Summary(s.getPersonId(), was == null ? 1 : was.count() + 1, last, all));
        }
        return List.copyOf(byPerson.values());
    }

    /** A person's last statement: their own last, else (having none of their own) the last absorbed. */
    public static Optional<Statement> lastOf(List<Statement> taken) {
        return summarise(taken.stream().sorted(java.util.Comparator.comparing(Statement::getId)).toList())
                .stream().findFirst().map(Summary::last);
    }

    /**
     * Take a statement for a person: record their due-total as it stands now and bind each of their
     * counting claims to the figure it has in that total; their other claims are left unbound.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
        return take(sheetId, user, personId, null);
    }

    /**
     * Take a statement for a person, now ({@code asOf} null) or as of a date on or before the sheet's
     * today. As of a date, the person's claims that counted at the end of that date are bound to
     * their figures as they stood then: every change made while the sheet's today was on or before
     * the date counts, every later change does not, and the date stands in for the sheet's today in
     * every figure. Their other claims are left unbound. A date after the sheet's today is refused,
     * as is a date before the person was added.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId, LocalDate asOf) {
        if (asOf == null) {
            return takeNow(sheetId, user, personId);
        }
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate today = sheets.today(sheetId);
        if (asOf.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A statement cannot be taken after today");
        }
        Person then = history.asOf(sheetId, Person.class, asOf).get(String.valueOf(personId));
        Sheet sheetThen = history.sheetAsOf(sheetId, asOf);
        if (then == null || sheetThen == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The person was not on the sheet on that date");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        List<List<Rate>> ratesThen = new java.util.ArrayList<>();
        ratesThen.add(List.copyOf(history.asOf(sheetId, Rate.class, asOf).values()));
        // The parent is not dated: the sheets above are as they are linked now, each one's rates as of the day.
        for (String ancestor : rateChain.ancestors(sheetId)) {
            ratesThen.add(List.copyOf(history.asOf(ancestor, Rate.class, asOf).values()));
        }
        Map<String, Claim> claimsThen = history.asOf(sheetId, Claim.class, asOf);
        Optional<Rate> rate = net.officefloor.hq.app.rate.RateChain.inForce(ratesThen, then.gradeOn(asOf), asOf);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFigure = false;
        int counted = 0;
        LocalDate latest = null;
        for (Claim c : claims.findBySheetIdAndPersonId(sheetId, personId)) {
            Claim was = claimsThen.get(String.valueOf(c.getId()));
            // A claim not yet made then, or then another person's, did not count in their statement.
            if (was == null || !Objects.equals(was.getPersonId(), c.getPersonId())
                    || !then.counts(was, asOf) || was.isDeferredOn(asOf)) {
                c.unbind();
                continue;
            }
            BigDecimal figure = figure(was, net.officefloor.hq.app.rate.RateChain.forClaim(ratesThen, then.gradeOn(was.getDate()), was),
                    RollupService.rounding(Optional.of(sheetThen), was, claimsThen.values()));
            // The claim is bound to its floored figure as shown then, with the late charge on it.
            BigDecimal bound = boundFigure(sheetThen, was, figure);
            c.bind(bound, boundLate(sheetThen, was, then.gradeOn(was.getDate()), bound));
            counted++;
            latest = later(latest, was.getDate());
            if (figure != null) {
                total = total.add(sheetThen.dueOf(was, then.gradeOn(was.getDate()), figure));
                anyFigure = true;
            }
        }
        BigDecimal dueTotal = rate.isEmpty() && !anyFigure ? null : sheetThen.capped(total, poolViews.cutTotals(sheetId, asOf).get(personId), latest);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, counted, asOf, user));
        claims.flush();
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted + " asof=" + asOf);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The later of two days; null is before every day. */
    private static LocalDate later(LocalDate a, LocalDate b) {
        return a == null || (b != null && b.isAfter(a)) ? b : a;
    }

    /** The rate of each holder of a claim, by person id: their own grade's on the claim's date. */
    private java.util.function.Function<Long, Optional<Rate>> holderRate(String sheetId, Claim c) {
        return id -> people.findByIdAndSheetId(id, sheetId)
                .flatMap(h -> rates.forClaim(sheetId, h.gradeOn(c.getDate()), c));
    }

    private Statement takeNow(String sheetId, String user, long personId) {
        // Statements and status changes on a sheet take turns, so the claims are read as they stand.
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate today = sheets.today(sheetId);
        Optional<Rate> rate = rates.inForce(sheetId, person.gradeOn(today), today);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFigure = false;
        int counted = 0;
        LocalDate latest = null;
        Sheet sheet = sheets.load(sheetId, user);
        List<Claim> personClaims = claims.findBySheetIdAndPersonId(sheetId, personId);
        for (Claim c : personClaims) {
            // A claim deferred past the sheet's today is left unbound, like any claim that does not count.
            if (!person.counts(c, today) || c.isDeferredOn(today)) {
                c.unbind();
                continue;
            }
            BigDecimal figure = figure(c, rates.forClaim(sheetId, person.gradeOn(c.getDate()), c),
                    RollupService.rounding(Optional.of(sheet), c, personClaims));
            String grade = person.gradeOn(c.getDate());
            BigDecimal due = figure == null ? null : sheet.dueOf(c, grade, figure);
            // The statement binds the floored figure and the late charge on it as shown now (an
            // already bound one stays as it is).
            BigDecimal bound = boundFigure(sheet, c, figure);
            c.bind(bound, boundLate(sheet, c, grade, bound));
            counted++;
            latest = later(latest, c.getDate());
            if (figure != null) {
                // A shared claim's own person counts its due less its holders' parts.
                total = total.add(Claim.ownPart(due, c.parts(due, holderRate(sheetId, c),
                        RollupService.rounding(Optional.of(sheet), c, personClaims))));
                anyFigure = true;
            }
        }
        // The parts the person holds of other people's shared claims, as their due-total counts them.
        List<Claim> all = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        Map<Long, Optional<Person>> owners = new java.util.HashMap<>();
        for (Claim c : all) {
            Optional<Claim.Share> held = c.getShareList().stream().filter(h -> h.personId() == personId).findFirst();
            if (held.isEmpty() || c.getPersonId() == null || c.isDeferredOn(today)) {
                continue;
            }
            Optional<Person> owner = owners.computeIfAbsent(c.getPersonId(), id -> people.findByIdAndSheetId(id, sheetId));
            if (owner.isEmpty() || !owner.get().counts(c, today)) {
                continue;
            }
            String grade = owner.get().gradeOn(c.getDate());
            BigDecimal figure = figure(c, rates.forClaim(sheetId, grade, c), RollupService.rounding(Optional.of(sheet), c, all));
            if (figure != null) {
                BigDecimal part = c.parts(sheet.dueOf(c, grade, figure), holderRate(sheetId, c),
                        RollupService.rounding(Optional.of(sheet), c, all)).get(personId);
                if (part != null) {
                    total = total.add(part);
                    anyFigure = true;
                }
            }
        }
        BigDecimal dueTotal = rate.isEmpty() && !anyFigure ? null : sheet.capped(total, poolViews.cutTotals(sheetId, null).get(personId), latest);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, counted, today, user));
        claims.flush();
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Cancel a person's last statement (a steward only): it is removed, and the claims it bound are
     * live again; a figure an earlier statement bound is not restored. Refused when the person has
     * no statement.
     */
    @Transactional
    public void cancelLast(String sheetId, String user, long personId) {
        sheets.lock(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may cancel a statement");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Statement last = lastOf(statements.findBySheetIdAndPersonId(sheetId, personId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No statement to cancel"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        for (Claim c : claims.findBySheetIdAndPersonId(sheetId, personId)) {
            if (c.isStated()) {
                c.unbind();
            }
        }
        statements.delete(last);
        statements.flush();
        claims.flush();
        audit.recordOnCommit("STATEMENT_CANCELLED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.recordChanges(sheetId, user, before);
    }

    /** The figure a statement binds a claim to: its figure raised to the floor in force on its date
     *  (a settled claim's frozen figure stays as it is; a correction has no floor). */
    private static BigDecimal boundFigure(Sheet sheet, Claim c, BigDecimal figure) {
        return figure == null || c.getSettledDue() != null ? figure : sheet.floored(c, figure);
    }

    /** The late charge a claim is bound to with its figure: the one it shows now (a settled
     *  claim's frozen figure bears none to bind); null with no figure. */
    private static BigDecimal boundLate(Sheet sheet, Claim c, String grade, BigDecimal figure) {
        if (figure == null || c.getSettledDue() != null) {
            return null;
        }
        return sheet.lateCharge(c, grade, figure);
    }

    /** A counting claim's figure in its person's due-total now: a settled claim's frozen figure, else
     *  the figure the last statement bound it to, else (live: not settled, or settled with no figure) its amount at the grade's rate in force on the
     *  claim's date (before late charge and floor); null when it has none. */
    private static BigDecimal figure(Claim c, Optional<Rate> rate, java.math.RoundingMode rounding) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isStated()) {
            return c.getStatedDue();
        }
        return rate.map(r -> r.dueOn(c.getAmount(), rounding)).orElse(null);
    }
}
