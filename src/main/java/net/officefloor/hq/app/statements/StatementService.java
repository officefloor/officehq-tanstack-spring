package net.officefloor.hq.app.statements;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.time.format.DateTimeParseException;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimStatus;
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
 * now (its figure plus its late charge, which then no longer follows the sheet's today; the floor is never bound), and leaves any other unbound, live again, until their next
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
    private final ClaimLogRepository log;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            SheetService sheets, Dues dues, Audit audit, Rollup rollup, AccessService access, ClaimLogRepository log) {
        this.access = access;
        this.log = log;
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
        Map<Long, List<Statement>> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(s.getPersonId(), id -> new ArrayList<>()).add(s);
        }
        List<StatementSummary> out = new ArrayList<>();
        byPerson.forEach((personId, theirs) -> out.add(summaryOf(theirs)));
        return out;
    }

    /**
     * Takes the person's statement: now when {@code asOfText} is blank, else as of that date (on or
     * before the sheet's today, and not before the person was added; otherwise refused, 422, and
     * nothing changes; not a date: 400).
     */
    @Transactional
    public StatementSummary take(String sheetId, String user, long personId, String asOfText) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        String text = asOfText == null ? "" : asOfText.strip();
        if (!text.isEmpty()) {
            LocalDate asOf;
            try {
                asOf = LocalDate.parse(text);
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
            }
            if (asOf.isAfter(today)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "the date is after the sheet's today");
            }
            if (!person.addedBy(asOf)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "the person was not on the sheet then");
            }
            return takeAsOf(sheetId, user, person, today, asOf);
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        // OPEN claims dated within a hold (and unbound) count in no live total, and a statement binds none of them
        BigDecimal total = dues.total(sheetId, person,
                theirs.stream().filter(claim -> claim.countsLive(person, today)).toList(), today);
        int bound = 0;
        for (Claim claim : theirs) {
            if (claim.countsLive(person, today)) {
                // the figure it shows now, late charge included (a figure an earlier statement bound stays as it was)
                claim.bind(dues.bindable(sheetId, person, claim, today), today);
                bound++;
            } else {
                claim.unbind();
            }
        }
        claims.saveAll(theirs);
        statements.saveAndFlush(new Statement(sheetId, personId, total, today, user));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user
                + " name=" + person.getName()
                + " due-total=" + (total == null ? "n/a" : total.toPlainString())
                + " claims=" + bound);
        rollup.recordChanges(sheetId, user, before);
        return summaryOf(statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(personId)).toList());
    }

    /**
     * A statement as of {@code asOf}: binds the person's claims that counted at the end of that
     * date to their figures as they stood then (only changes made while the sheet's today was on or
     * before it count; the date stands in for the sheet's today), leaves every other claim of theirs
     * unbound, and records that day's due-total under that date.
     */
    private StatementSummary takeAsOf(String sheetId, String user, Person person, LocalDate today, LocalDate asOf) {
        long personId = person.getId();
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Dues.Past past = dues.past(sheetId, asOf);
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        Map<Long, ClaimStatus> statusThen = new LinkedHashMap<>();
        for (Claim claim : theirs) {
            List<ClaimLogEntry> entries = log.findByClaimIdOrderByIdAsc(claim.getId());
            ClaimStatus status = ClaimLogEntry.statusAt(entries, asOf, claim.getStatus());
            if (status != null) {
                statusThen.put(claim.getId(), status);
            }
        }
        List<Claim> counting = theirs.stream()
                .filter(claim -> claim.countsAsOf(statusThen.get(claim.getId()), person, asOf)).toList();
        BigDecimal total = dues.totalAsOf(sheetId, person, counting, statusThen, past);
        Map<Long, BigDecimal> figures = new LinkedHashMap<>();
        for (Claim claim : counting) {
            figures.put(claim.getId(), dues.bindableAsOf(sheetId, person, claim, statusThen.get(claim.getId()), past));
        }
        for (Claim claim : theirs) {
            if (figures.containsKey(claim.getId())) {
                claim.bind(figures.get(claim.getId()), today);
            } else {
                claim.unbind();
            }
        }
        claims.saveAll(theirs);
        statements.saveAndFlush(new Statement(sheetId, personId, total, asOf, user));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user
                + " name=" + person.getName()
                + " due-total=" + (total == null ? "n/a" : total.toPlainString())
                + " claims=" + counting.size()
                + " asof=" + asOf);
        rollup.recordChanges(sheetId, user, before);
        return summaryOf(statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(personId)).toList());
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
            return new StatementSummary(personId, 0, null, null, List.of());
        }
        return summaryOf(theirStatements.subList(0, theirStatements.size() - 1));
    }

    /**
     * Carries a person's statements over to another person (on this or another sheet), as their
     * person merges into or transfers to them: the receiving person's count becomes their own plus
     * the other's, and their last statement stays theirs (having none, it becomes the other's).
     * The statements keep their figures, dates and takers; the order is the other's, then the
     * receiving person's own.
     */
    @Transactional
    public void carryOver(String fromSheet, Long fromId, String toSheet, Long toId) {
        List<Statement> theirs = statements.findBySheetIdOrderByIdAsc(fromSheet).stream()
                .filter(s -> fromId.equals(s.getPersonId())).toList();
        if (theirs.isEmpty()) {
            return;
        }
        List<Statement> own = statements.findBySheetIdOrderByIdAsc(toSheet).stream()
                .filter(s -> toId.equals(s.getPersonId())).toList();
        statements.deleteAll(theirs);
        statements.deleteAll(own);
        statements.flush();
        for (Statement s : theirs) {
            statements.save(new Statement(toSheet, toId, s.getDueTotal(), s.getDate(), s.getTakenBy()));
        }
        for (Statement s : own) {
            statements.save(new Statement(toSheet, toId, s.getDueTotal(), s.getDate(), s.getTakenBy()));
        }
        statements.flush();
    }

    /** The person's summary from their statements in the order they were taken (none empty). */
    private static StatementSummary summaryOf(List<Statement> theirs) {
        Statement s = theirs.get(theirs.size() - 1);
        List<StatementSummary.Line> lines = theirs.stream()
                .sorted(Comparator.comparing(Statement::getDate)) // stable: ties keep taken order
                .map(t -> new StatementSummary.Line(t.getDate().toString(),
                        t.getDueTotal() == null ? null : t.getDueTotal().toPlainString()))
                .toList();
        return new StatementSummary(s.getPersonId(), theirs.size(),
                s.getDueTotal() == null ? null : s.getDueTotal().toPlainString(), s.getDate().toString(), lines);
    }
}
