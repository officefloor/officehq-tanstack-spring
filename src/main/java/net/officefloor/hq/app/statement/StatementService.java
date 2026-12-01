package net.officefloor.hq.app.statement;

import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Delegations;
import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.history.SheetAsOf;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatementService {

    /** A person's statements: how many were taken, the last one (null when none), and all of them by
     *  statement date, oldest first (those of a date in the order they count among the person's). */
    public record Summary(Long personId, int count, Statement last, List<Statement> byDate) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RollupService rollup;
    private final SheetService sheets;
    private final Audit audit;

    private final ViewerGuard viewers;
    private final Delegations delegations;
    private final SheetAsOf sheetAsOf;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
            PersonRepository people, RollupService rollup, SheetService sheets, Audit audit, ViewerGuard viewers,
            Delegations delegations, SheetAsOf sheetAsOf) {
        this.sheetAsOf = sheetAsOf;
        this.viewers = viewers;
        this.delegations = delegations;
        this.statements = statements;
        this.claims = claims;
        this.claimService = claimService;
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Each person's statement summary, for those with any. */
    @Transactional(readOnly = true)
    public List<Summary> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        List<Statement> ordered = new ArrayList<>(statements.findBySheetIdOrderByIdAsc(sheetId));
        ordered.sort(java.util.Comparator.comparing(Statement::getListOrder).thenComparing(Statement::getId));
        for (Statement s : ordered) {
            Summary was = byPerson.get(s.getPersonId());
            List<Statement> all = was == null ? new ArrayList<>() : new ArrayList<>(was.byDate());
            all.add(s);
            byPerson.put(s.getPersonId(), new Summary(s.getPersonId(), all.size(), s, all));
        }
        return byPerson.values().stream().map(sm -> {
            List<Statement> byDate = new ArrayList<>(sm.byDate());
            byDate.sort(java.util.Comparator.comparing(Statement::getStatementDate)); // stable: keeps list order within a date
            return new Summary(sm.personId(), sm.count(), sm.last(), List.copyOf(byDate));
        }).toList();
    }

    /** What a statement takes: the person's due-total (null when n/a) and the figure (null when n/a) of each
     *  claim of theirs that counts, by claim id. */
    private record Taken(BigDecimal dueTotal, Map<Long, BigDecimal> figures) {
    }

    /**
     * Take a statement for the person: record their due-total now, bind each of their counting claims
     * (all but the OPEN and PENDING ones dated within a hold of the person, and not already bound) to its due as shown now (late charge and floor included, so its late charge no longer follows the sheet's today; a claim already bound keeps its bound figure; a settled one its frozen due), and release the rest (live again).
     * Given a date (on or before the sheet's today), the statement is taken as of the end of that date: the
     * due-total, the claims that count and their figures are as every change made while the sheet's today
     * was on or before it left them, with that date standing in for the sheet's today; refused when the date
     * is after the sheet's today or the person was not on the sheet then.
     */
    @Transactional
    public Statement take(String sheetId, String user, Long personId, LocalDate asOf) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        if (asOf != null && asOf.isAfter(today)) {
            throw new InvalidStatementDateException("A statement date is not after the sheet's today " + today);
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        // worked out before this transaction writes anything (the sheet as of the date is rebuilt in a
        // transaction of its own, then thrown away)
        Taken taken;
        if (asOf == null) {
            taken = taken(sheetId, personId);
        } else {
            synchronized (SheetAsOf.lockFor(sheetId)) {
                taken = sheetAsOf.atEndOf(sheetId, asOf, then -> {
                    if (!then.hadPerson(personId)) {
                        throw new InvalidStatementDateException(person.getName() + " was not on the sheet on " + asOf);
                    }
                    return taken(sheetId, personId);
                });
            }
        }

        RollupService.Snapshot before = rollup.capture(sheetId);
        int counted = 0;
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)) {
            if (taken.figures().containsKey(claim.getId())) {
                claim.bind(taken.figures().get(claim.getId()));
                counted++;
            } else {
                claim.unbind();
            }
        }
        claims.flush();
        String by = user.trim();
        BigDecimal dueTotal = taken.dueTotal();
        long order = statements.findFirstBySheetIdAndPersonIdOrderByListOrderDescIdDesc(sheetId, personId)
                .map(s -> s.getListOrder() + 1).orElse(1L);
        Statement statement = statements.saveAndFlush(
                new Statement(sheetId, personId, dueTotal, counted, today, by, asOf, order));
        List<String> fields = new ArrayList<>(List.of("name=" + person.getName(),
                "due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString()), "claims=" + counted));
        if (asOf != null) {
            fields.add("asof=" + asOf);
        }
        audit.change("STATEMENT", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return statement;
    }

    /** The person's due-total and counting claims' figures on the sheet as the transaction sees it. */
    private Taken taken(String sheetId, Long personId) {
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        // OPEN claims dated within a hold (and not bound) do not count, so the statement neither totals nor binds them
        List<Claim> live = mine.stream().filter(c -> RollupService.countsLive(person, c, today)).toList();
        // the due-total as the sheet shows it: the parts of others' claims shared with them included
        RollupService.Figures shown = rollup.capture(sheetId).people().get(personId);
        BigDecimal dueTotal = shown != null ? shown.dueTotal() : rollup.dueTotal(sheetId, person, today, live);
        Map<Long, BigDecimal> figures = new HashMap<>();
        for (Claim claim : live) {
            if (claim.getStatus().counts()) {
                figures.put(claim.getId(), rollup.due(sheetId, person, claim));
            }
        }
        return new Taken(dueTotal, figures);
    }

    /**
     * Cancel the person's last statement: refused for anyone but a steward (in their own right or by a
     * delegation in force) and for a person with no statement. The claims it bound are live again (a figure
     * bound by a statement before it is not restored); the statement before it becomes the last.
     */
    @Transactional
    public void cancel(String sheetId, String user, Long personId) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (!delegations.isSteward(sheetId, user) && delegations.actingFor(sheetId, user) == null) {
            throw new ActionRefusedException("Only a steward may cancel a statement");
        }
        Statement last = statements.findFirstBySheetIdAndPersonIdOrderByListOrderDescIdDesc(sheetId, personId)
                .orElseThrow(() -> new NoStatementException(person.getName() + " has no statement to cancel"));

        RollupService.Snapshot before = rollup.capture(sheetId);
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)) {
            if (claim.isStated()) {
                claim.unbind();
            }
        }
        claims.flush();
        statements.delete(last);
        statements.flush();
        audit.change("STATEMENT_CANCELLED", sheetId, user, "name=" + person.getName(),
                "due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.record(sheetId, user, before);
    }
}
