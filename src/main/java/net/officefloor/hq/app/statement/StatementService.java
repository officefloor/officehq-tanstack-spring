package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Statements: each binds a person's counting claims to the figures they have when it is taken. */
@Service
public class StatementService {

    /** Shown for a due-total whose grade has no rate. */
    public static final String NA = "n/a";

    /** A person's statements: how many were taken, and the last one's due-total and date. */
    public record Summary(long personId, int count, String dueTotal, LocalDate date) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final SettingsService settings;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
            PersonRepository people, RateRepository rates, SheetService sheets, Audit audit, RollupService rollup,
            SettingsService settings) {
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
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            Summary was = byPerson.get(s.getPersonId());
            byPerson.put(s.getPersonId(),
                    new Summary(s.getPersonId(), was == null ? 1 : was.count() + 1, s.getDueTotal(), s.getTakenOn()));
        }
        return List.copyOf(byPerson.values());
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
        RollupService.Snapshot before = rollup.snapshot(sheetId);

        long cents = 0;
        int counting = 0;
        boolean kept = false;
        for (Claim c : theirs) {
            if (!person.counts(c, today)) {
                c.unbind();
                continue;
            }
            // The statement binds the rate figure (under the late charge and floor); its due-total is what each claim shows.
            BigDecimal figure = claimService.figure(sheetId, person, c);
            BigDecimal shown = claimService.shown(sheetId, user, person, c);
            counting++;
            if (figure != null) {
                cents += shown.movePointRight(2).longValueExact();
                if ((c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null) || (c.isStated() && c.getStatus().isBound())
                        || !Objects.equals(person.gradeOn(c.getDate()), person.gradeOn(today))
                        // priced at a rate that was in force on its date, though none is today (it has ended)
                        || !c.getDate().isAfter(today)) {
                    kept = true;
                }
            }
            c.bind(figure);
        }
        boolean rateToday = Rate.inForce(rates.findBySheetIdAndGrade(sheetId, person.gradeOn(today)),
                person.gradeOn(today), today).isPresent();
        cents = sheets.load(sheetId, user).capped(cents);
        String dueTotal = !rateToday && !kept ? NA : BigDecimal.valueOf(cents, 2).toPlainString();
        claims.saveAllAndFlush(theirs);
        Statement taken = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, today, counting, user));
        audit.change("STATEMENT", sheetId, user, "name=" + person.getName(), "due-total=" + dueTotal,
                "claims=" + counting);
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
