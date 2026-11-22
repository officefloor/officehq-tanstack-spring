package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Statements: taking one records the person's due-total at that moment and binds each of their
 * claims that counts to the figure it has then; their claims that do not count are freed (live
 * again). A bound claim keeps its figure until the person's next statement.
 */
@Service
public class StatementService {

    /**
     * A person's statements: how many, the last one's due-total (null where n/a) and date, and each
     * one still standing (their own and those carried to them), oldest first by the day taken.
     */
    public record Summary(int count, BigDecimal lastDueTotal, LocalDate lastDate, List<Line> lines) {
    }

    /** One statement still standing: its date and due-total (null where n/a). */
    public record Line(LocalDate date, BigDecimal dueTotal) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final DueService dues;
    private final Audit audit;
    private final AccessService access;
    private final StatementBindingRepository bindings;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            SheetService sheets, DueService dues, Audit audit, AccessService access,
            StatementBindingRepository bindings) {
        this.access = access;
        this.bindings = bindings;
        this.statements = statements;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.dues = dues;
        this.audit = audit;
    }

    /** Each person's statement summary, by person id; a person with none is left out. */
    @Transactional(readOnly = true)
    public Map<Long, Summary> summaries(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Map<Long, List<Statement>> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheet)) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s);
        }
        Map<Long, Summary> out = new LinkedHashMap<>();
        byPerson.forEach((person, taken) -> {
            Statement last = lastOf(taken);
            List<Line> lines = taken.stream()
                    .sorted(java.util.Comparator.comparing(Statement::getTakenOn).thenComparing(Statement::getId))
                    .map(t -> new Line(t.getDate(), t.getDueTotal()))
                    .toList();
            out.put(person, new Summary(taken.size(), last.getDueTotal(), last.getDate(), lines));
        });
        return out;
    }

    /**
     * A person's last statement among theirs (in the order taken): their own last, else (having
     * none of their own) the last carried to them by a merge or a transfer; null for none.
     */
    static Statement lastOf(List<Statement> taken) {
        Statement own = null;
        Statement carried = null;
        for (Statement s : taken) {
            if (s.isCarried()) {
                carried = s;
            } else {
                own = s;
            }
        }
        return own != null ? own : carried;
    }

    /**
     * Carries the person's statements to the person they are merged or transferred into (on the
     * same or another sheet): they count among that person's statements, whose own last statement
     * stays their last. The person's own statements and bindings are dropped.
     */
    @Transactional
    public void carry(String fromSheet, Long fromId, String toSheet, Long toId) {
        List<Statement> own = statements.findBySheetIdAndPersonId(fromSheet, fromId).stream()
                .sorted(java.util.Comparator.comparing(Statement::getId)).toList();
        for (Statement s : own) {
            statements.save(s.carryTo(toSheet, toId));
        }
        statements.deleteAll(own);
        bindings.deleteAll(bindings.findBySheetIdAndPersonIdOrderByIdAsc(fromSheet, fromId));
        statements.flush();
        bindings.flush();
    }

    /** Takes a statement for the person, writing STATEMENT. */
    @Transactional
    public Statement take(String sheet, String user, Long personId) {
        // Lock the sheet so statements and figures taken at once do not interleave.
        sheets.lock(sheet);
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        LocalDate today = sheets.today(sheet);
        DueService.Dues now = dues.dues(sheet);
        BigDecimal dueTotal = now.people().get(personId);
        int counted = 0;
        List<StatementBinding.Bound> bound = new ArrayList<>();
        for (Claim c : claims.findBySheetIdAndPersonId(sheet, personId)) {
            // An OPEN or PENDING claim a retirement leaves out (or a deferred one) does not count, so a statement leaves it live.
            boolean counts = ClaimService.counts(c, person, today);
            if (counts) {
                // A statement binds the due as shown, late charge and floor included.
                c.bindToStatement(now.claims().get(c.getId()));
                bound.add(new StatementBinding.Bound(c.getId(), c.getStatedDue()));
                counted++;
            } else {
                c.unbindFromStatement();
            }
        }
        claims.flush();
        bindings.save(new StatementBinding(sheet, personId, today, bound));
        Statement statement = statements.saveAndFlush(
                new Statement(sheet, personId, dueTotal, counted, today, user.strip()));
        audit.recordOnCommit("STATEMENT sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.setScale(2).toPlainString())
                + " claims=" + counted);
        return statement;
    }

    /**
     * Takes a statement for the person as of a date on or before the sheet's today (null: now),
     * writing STATEMENT with asof=<date> at its end. Their claims are taken as they stood at the end
     * of that date (only changes made while the sheet's today was on or before it count, see
     * {@link DueService#asOf}): those that counted then are bound to their figures then, the rest
     * freed. Refused for a date after the sheet's today, or one before the person was added.
     */
    @Transactional
    public Statement take(String sheet, String user, Long personId, LocalDate asOf) {
        if (asOf == null) {
            return take(sheet, user, personId);
        }
        sheets.lock(sheet);
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        LocalDate today = sheets.today(sheet);
        if (asOf.isAfter(today)) {
            throw new StatementRefusedException("A statement is taken as of a date on or before the sheet's today");
        }
        if (!person.existedAsOf(asOf)) {
            throw new StatementRefusedException("The person had not been added by " + asOf);
        }
        DueService.AsOf then = dues.asOf(sheet, person, asOf, boundAsOf(sheet, personId, asOf));
        int counted = 0;
        List<StatementBinding.Bound> bound = new ArrayList<>();
        for (Claim c : claims.findBySheetIdAndPersonId(sheet, personId)) {
            if (then.counted().contains(c.getId())) {
                c.bindToStatement(then.dues().get(c.getId()));
                bound.add(new StatementBinding.Bound(c.getId(), c.getStatedDue()));
                counted++;
            } else {
                c.unbindFromStatement();
            }
        }
        claims.flush();
        bindings.save(new StatementBinding(sheet, personId, today, bound));
        BigDecimal dueTotal = then.dueTotal();
        Statement statement = statements.saveAndFlush(
                new Statement(sheet, personId, dueTotal, counted, today, user.strip(), asOf));
        audit.recordOnCommit("STATEMENT sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.setScale(2).toPlainString())
                + " claims=" + counted + " asof=" + asOf);
        return statement;
    }

    /**
     * The person's claims bound by a statement at the end of the date, with their stated figures:
     * those the last binding made while the sheet's today was on or before it bound (a cancel binds
     * none).
     */
    private Map<Long, BigDecimal> boundAsOf(String sheet, Long personId, LocalDate asOf) {
        StatementBinding last = null;
        for (StatementBinding b : bindings.findBySheetIdAndPersonIdOrderByIdAsc(sheet, personId)) {
            if (!b.getOn().isAfter(asOf)) {
                last = b;
            }
        }
        Map<Long, BigDecimal> out = new HashMap<>();
        if (last != null) {
            for (StatementBinding.Bound b : last.getClaims()) {
                out.put(b.getClaimId(), b.getStatedDue());
            }
        }
        return out;
    }

    /**
     * Cancels the person's last statement (a steward only), writing STATEMENT_CANCELLED. The claims
     * it bound are live again: every statement rebinds or frees all of the person's claims, so the
     * ones still stated are exactly those it bound, and a figure an earlier statement bound is not
     * restored. Refused for anyone else, or for a person with no statement.
     */
    @Transactional
    public Statement cancelLast(String sheet, String user, Long personId) {
        sheets.lock(sheet);
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        if (!access.isSteward(sheet, user)) {
            throw new StatementCancelRefusedException("Only a steward may cancel a statement");
        }
        Statement last = java.util.Optional.ofNullable(lastOf(statements.findBySheetIdAndPersonId(sheet, personId)
                        .stream().sorted(java.util.Comparator.comparing(Statement::getId)).toList()))
                .orElseThrow(() -> new StatementCancelRefusedException("The person has no statement"));
        for (Claim c : claims.findBySheetIdAndPersonId(sheet, personId)) {
            if (c.isStated()) {
                c.unbindFromStatement();
            }
        }
        claims.flush();
        bindings.save(new StatementBinding(sheet, personId, sheets.today(sheet), List.of()));
        statements.delete(last);
        statements.flush();
        audit.recordOnCommit("STATEMENT_CANCELLED sheet=" + sheet + " by=" + user.strip() + " name="
                + person.getName() + " due-total="
                + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().setScale(2).toPlainString()));
        return last;
    }
}
