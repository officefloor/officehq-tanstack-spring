package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.history.SheetHistory;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Statements: each binds a person's counting claims to the figures they have when it is taken. */
@Service
public class StatementService {

    /** Shown for a due-total whose grade has no rate. */
    public static final String NA = "n/a";

    /**
     * A person's statements: how many were taken, the last one's due-total and date, and each one
     * still standing as a line, oldest first (by date; carried ones sit among them by date).
     */
    public record Summary(long personId, int count, String dueTotal, LocalDate date, List<Line> lines) {
    }

    /** One statement still standing: its date and due-total (two decimals, or n/a). */
    public record Line(LocalDate date, String dueTotal) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RateChain rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final SettingsService settings;
    private final ObjectProvider<PoolService> pools;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
            PersonRepository people, RateChain rates, SheetService sheets, Audit audit, RollupService rollup,
            SettingsService settings, ObjectProvider<PoolService> pools) {
        this.pools = pools;
        this.rollup = rollup;
        this.settings = settings;
        this.statements = statements;
        this.claims = claims;
        this.claimService = claimService;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Each person on the sheet with a statement, summarised. */
    @Transactional
    public List<Summary> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, List<Statement>> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s);
        }
        List<Summary> summaries = new ArrayList<>();
        byPerson.forEach((personId, theirs) -> {
            Statement last = theirs.get(theirs.size() - 1);
            List<Line> lines = theirs.stream()
                    .map(s -> new Line(s.getTakenOn(), s.getDueTotal()))
                    .toList();
            summaries.add(new Summary(personId, theirs.size(), last.getDueTotal(), last.getTakenOn(), lines));
        });
        return summaries;
    }

    /**
     * What a statement binds: each counting claim's figure (by claim id; null for n/a), how many
     * counted, and the person's due-total (two decimals, or n/a).
     */
    public record Figures(Map<Long, BigDecimal> bound, int counting, String dueTotal) {
    }

    /**
     * Take a statement for a person: record their due-total now, bind each counting claim of theirs
     * to the figure it shows now and unbind the rest.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        List<Claim> theirs = claims.lockBySheetIdAndPersonId(sheetId, personId);
        return bind(sheetId, user, person, theirs, figures(sheetId, user, person, theirs, today), today, null);
    }

    /**
     * The figures a statement taken for the person as of the sheet's today would bind. Inside a
     * transaction where {@link net.officefloor.hq.app.history.SheetHistory} has put the sheet back as
     * it stood at the end of a date, these are the figures as of that date: only the claims that
     * existed then are taken.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Figures figuresAsOf(String sheetId, String user, long personId, SheetHistory.AsOf asOf) {
        if (!asOf.people().contains(personId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The person was not on the sheet on " + asOf.date() + ".");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        List<Claim> theirs = claims.listBySheetId(sheetId).stream()
                .filter(c -> c.getPersonId().equals(personId) && asOf.claims().contains(c.getId()))
                .toList();
        return figures(sheetId, user, person, theirs, sheets.today(sheetId, user));
    }

    /**
     * Take a statement for a person as of a date: bind each claim of theirs that counted at the end
     * of it to the figure {@code figures} worked out for it then, and unbind the rest. The statement
     * is dated {@code asOf}.
     */
    @Transactional
    public Statement takeAsOf(String sheetId, String user, long personId, LocalDate asOf, Figures figures) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        List<Claim> theirs = claims.lockBySheetIdAndPersonId(sheetId, personId);
        return bind(sheetId, user, person, theirs, figures, asOf, asOf);
    }

    /** The figures a statement for the person would bind, with {@code today} as the sheet's today. */
    private Figures figures(String sheetId, String user, Person person, List<Claim> theirs, LocalDate today) {
        Map<Long, BigDecimal> bound = new LinkedHashMap<>();
        long cents = 0;
        boolean kept = false;
        for (Claim c : theirs) {
            if (!person.counts(c, today)) {
                continue;
            }
            // The statement binds each claim's due as shown now, late charge and floor included (a claim
            // already bound keeps the figure it shows); its due-total is what each claim shows.
            BigDecimal shown = claimService.shown(sheetId, user, person, c);
            if (shown != null) {
                cents += shown.movePointRight(2).longValueExact();
                if ((c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null) || (c.isStated() && c.getStatus().isBound())
                        || !Objects.equals(person.gradeOn(c.getDate()), person.gradeOn(today))
                        // priced at a rate that was in force on its date, though none is today (it has ended)
                        || !c.getDate().isAfter(today)) {
                    kept = true;
                }
            }
            bound.put(c.getId(), shown);
        }
        // As the person's due-total on the screen: each holder of a share of a claim takes their part
        // of what it shows, the claim's own person the rest.
        Map<Long, List<net.officefloor.hq.app.claim.ClaimShare>> sharesOf = claimService.shares(sheetId);
        Sheet sheet = sheets.load(sheetId, user);
        List<Claim> sheetClaims = sharesOf.isEmpty() ? List.of() : claims.findBySheetIdOrderByIdDesc(sheetId);
        List<Rate> sheetRates = sharesOf.isEmpty() ? List.of() : rates.of(sheetId);
        for (Claim c : theirs) {
            BigDecimal shown = bound.get(c.getId());
            if (shown == null) {
                continue;
            }
            long whole = shown.movePointRight(2).longValueExact();
            for (net.officefloor.hq.app.claim.ClaimShare s : sharesOf.getOrDefault(c.getId(), List.of())) {
                Person holder = people.findByIdAndSheetId(s.getPersonId(), sheetId).orElse(null);
                if (holder != null) {
                    cents -= RollupService.holderPart(sheet, sheetClaims, sheetRates, c, s, holder, whole);
                }
            }
        }
        if (!sharesOf.isEmpty()) {
            for (Claim c : claims.listBySheetId(sheetId)) {
                if (c.getPersonId().equals(person.getId())) {
                    continue;
                }
                for (net.officefloor.hq.app.claim.ClaimShare s : sharesOf.getOrDefault(c.getId(), List.of())) {
                    if (!s.getPersonId().equals(person.getId())) {
                        continue;
                    }
                    Person owner = people.findByIdAndSheetId(c.getPersonId(), sheetId).orElse(null);
                    if (owner == null || !owner.counts(c, today)) {
                        continue;
                    }
                    BigDecimal shown = claimService.shown(sheetId, user, owner, c);
                    if (shown != null) {
                        cents += RollupService.holderPart(sheet, sheetClaims, sheetRates, c, s, person,
                                shown.movePointRight(2).longValueExact());
                        kept = kept || RollupService.pricedFor(sheetRates, c, person);
                    }
                }
            }
        }
        boolean rateToday = Rate.inForce(rates.of(sheetId),
                person.gradeOn(today), today).isPresent();
        // the cap covers the person's due-total plus their cut total
        long cut = !sheet.hasAnyCap() ? 0 : pools.getObject().personCutCents(sheet).getOrDefault(person.getId(), 0L);
        // the cap in force on the date of the person's latest counting claim
        LocalDate latest = theirs.stream().filter(c -> person.counts(c, today)).map(Claim::getDate)
                .max(java.util.Comparator.naturalOrder()).orElse(null);
        cents = sheet.capped(cents, cut, latest);
        String dueTotal = !rateToday && !kept ? NA : BigDecimal.valueOf(cents, 2).toPlainString();
        return new Figures(bound, bound.size(), dueTotal);
    }

    /** Bind the person's claims as {@code figures} says, record the statement dated {@code takenOn} and audit it. */
    private Statement bind(String sheetId, String user, Person person, List<Claim> theirs, Figures figures,
            LocalDate takenOn, LocalDate asOf) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        for (Claim c : theirs) {
            if (figures.bound().containsKey(c.getId())) {
                c.bind(figures.bound().get(c.getId()));
            } else {
                c.unbind();
            }
        }
        claims.saveAllAndFlush(theirs);
        Statement taken = statements.saveAndFlush(
                new Statement(sheetId, person.getId(), figures.dueTotal(), takenOn, figures.counting(), user));
        List<String> fields = new ArrayList<>(List.of("name=" + person.getName(), "due-total=" + figures.dueTotal(),
                "claims=" + figures.counting()));
        if (asOf != null) {
            fields.add("asof=" + asOf);
        }
        audit.change("STATEMENT", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
        return taken;
    }

    /**
     * Cancel the person's last statement (a steward only): the claims it bound are live again (a
     * figure an earlier statement bound is not restored) and the statement is removed. Refused (403)
     * for anyone else, (409) when the person has no statement.
     */
    @Transactional
    public void cancel(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can cancel a statement.");
        }
        List<Claim> theirs = claims.lockBySheetIdAndPersonId(sheetId, personId);
        Statement last = statements.findFirstBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "The person has no statement."));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        for (Claim c : theirs) {
            if (c.isStated()) {
                c.unbind();
            }
        }
        claims.saveAllAndFlush(theirs);
        statements.delete(last);
        statements.flush();
        audit.change("STATEMENT_CANCELLED", sheetId, user, "name=" + person.getName(), "due-total=" + last.getDueTotal());
        rollup.audit(sheetId, user, before);
    }
}
