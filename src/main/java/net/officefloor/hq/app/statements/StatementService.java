package net.officefloor.hq.app.statements;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.Dues;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Statements of people's dues. Taking one records the person's due-total now and binds each of
 * their claims that counts live now (not an OPEN claim of a person on hold) to the figure it has
 * now (its rate figure: the floor and the late charge are never bound), and leaves any other unbound, live again, until their next
 * statement.
 */
@Service
public class StatementService {

    private final StatementRepository statements;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final SheetService sheets;
    private final Dues dues;
    private final Audit audit;
    private final Rollup rollup;
    private final AccessService access;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            SheetService sheets, Dues dues, Audit audit, Rollup rollup, AccessService access) {
        this.access = access;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.dues = dues;
        this.audit = audit;
        this.rollup = rollup;
    }

    /** Each person's statement summary, for those who have had one taken. */
    @Transactional(readOnly = true)
    public List<StatementSummary> summaries(String sheetId) {
        Map<Long, long[]> counts = new LinkedHashMap<>();
        Map<Long, Statement> last = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            counts.computeIfAbsent(s.getPersonId(), id -> new long[1])[0]++;
            last.put(s.getPersonId(), s);
        }
        List<StatementSummary> out = new ArrayList<>();
        last.forEach((personId, s) -> out.add(summaryOf(s, counts.get(personId)[0])));
        return out;
    }

    @Transactional
    public StatementSummary take(String sheetId, String user, long personId) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        // OPEN claims dated within a hold (and unbound) count in no live total, and a statement binds none of them
        BigDecimal total = dues.total(sheetId, person,
                theirs.stream().filter(claim -> claim.countsLive(person, today)).toList(), today);
        int bound = 0;
        for (Claim claim : theirs) {
            if (claim.countsLive(person, today)) {
                // the figure it shows now (a figure an earlier statement bound stays as it was)
                claim.bind(dues.figure(sheetId, person, claim));
                bound++;
            } else {
                claim.unbind();
            }
        }
        claims.saveAll(theirs);
        Statement taken = statements.saveAndFlush(new Statement(sheetId, personId, total, today, user));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user
                + " name=" + person.getName()
                + " due-total=" + (total == null ? "n/a" : total.toPlainString())
                + " claims=" + bound);
        rollup.recordChanges(sheetId, user, before);
        long count = statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(personId)).count();
        return summaryOf(taken, count);
    }

    /**
     * A steward cancels the person's last statement: the claims it bound become live again (a figure
     * an earlier statement bound is not restored), and the statement before it, if any, is the last.
     * Anyone else, or a person with no statement, is refused and nothing changes. Returns the
     * person's summary now (count 0 and no figures when none is left).
     */
    @Transactional
    public StatementSummary cancel(String sheetId, String user, long personId) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        access.refuseUnlessSteward(sheetId, user, "cancel a statement");
        List<Statement> theirStatements = statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(personId)).toList();
        if (theirStatements.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "the person has no statement");
        }
        Statement last = theirStatements.get(theirStatements.size() - 1);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        for (Claim claim : theirs) {
            if (claim.isStated()) {
                claim.unbind();
            }
        }
        claims.saveAll(theirs);
        statements.delete(last);
        statements.flush();
        audit.recordOnCommit("STATEMENT_CANCELLED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName()
                + " due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.recordChanges(sheetId, user, before);
        if (theirStatements.size() == 1) {
            return new StatementSummary(personId, 0, null, null);
        }
        return summaryOf(theirStatements.get(theirStatements.size() - 2), theirStatements.size() - 1);
    }

    private static StatementSummary summaryOf(Statement s, long count) {
        return new StatementSummary(s.getPersonId(), count,
                s.getDueTotal() == null ? null : s.getDueTotal().toPlainString(), s.getDate().toString());
    }
}
