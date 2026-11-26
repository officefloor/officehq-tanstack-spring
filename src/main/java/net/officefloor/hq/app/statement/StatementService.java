package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatementService {

    private final StatementRepository statements;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            RateRepository rates, SheetService sheets, ApplicationEventPublisher events, RollupService rollup) {
        this.rollup = rollup;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    /** Every statement on the sheet, oldest first. */
    @Transactional(readOnly = true)
    public List<Statement> list(String sheetId) {
        sheets.get(sheetId);
        return statements.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Take a statement for the person: record their due-total now (held to the sheet's cap), bind each of their claims that
     * counts to the figure it shows now, and unbind each that does not.
     */
    @Transactional
    public Statement take(String sheetId, Long personId, String user) {
        return rollup.tracking(sheetId, user, () -> {
            LocalDate today = sheets.today(sheetId);
            Person person = people.lockByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            List<Claim> mine = claims.findBySheetIdAndPersonId(sheetId, personId);
            boolean anyFixed = false;
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            int counted = 0;
            for (Claim c : mine) {
                if (!RollupService.counts(person, c, today)) {
                    c.bind(false, null);
                    continue;
                }
                counted++;
                BigDecimal figure = figure(sheetId, person, c);
                // The total is the dues as shown now, late charges included; the claim is bound to the
                // rate figure under its charge and floor, which keep following the sheet's today.
                BigDecimal shown = rollup.due(sheetId, person, c);
                if (shown != null) {
                    total = total.add(shown);
                }
                if (c.getSettledDue() != null || (c.isBound() && c.getStatedDue() != null)
                        || (shown != null && !c.getDate().isAfter(today))) {
                    // A fixed figure, or a figure at a grade the person had up to today, keeps the total.
                    anyFixed = true;
                }
                c.bind(true, figure);
            }
            claims.saveAll(mine);
            // As the screen shows it: n/a when the grade in force today has no rate in force today and no
            // counting claim keeps a fixed figure or has one dated up to today.
            boolean rateToday = rates.findInForce(sheetId, person.gradeOn(today), today).isPresent();
            String dueTotal = !rateToday && !anyFixed ? "n/a" : sheets.get(sheetId).capped(total).toPlainString();
            Statement saved = statements.save(new Statement(sheetId, personId, today, dueTotal, counted));
            events.publishEvent(new AuditEvent("STATEMENT", sheetId, user.strip(),
                    "name=" + person.getName(), "due-total=" + dueTotal, "claims=" + counted));
            return saved;
        });
    }

    /**
     * Cancel the person's last statement: the claims it bound become live again (a figure bound by a statement
     * before it is not restored), and the statement is removed. Refused (409) when the person has none.
     */
    @Transactional
    public Statement cancel(String sheetId, Long personId, String user) {
        return rollup.tracking(sheetId, user, () -> {
            Person person = people.lockByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            Statement last = statements.findFirstBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "The person has no statement"));
            // Every statement re-binds all of the person's claims, so the claims bound now are those the last bound.
            List<Claim> mine = claims.findBySheetIdAndPersonId(sheetId, personId);
            for (Claim c : mine) {
                if (c.isStated()) {
                    c.bind(false, null);
                }
            }
            claims.saveAll(mine);
            statements.delete(last);
            events.publishEvent(new AuditEvent("STATEMENT_CANCELLED", sheetId, user.strip(),
                    "name=" + person.getName(), "due-total=" + last.getDueTotal()));
            return last;
        });
    }

    /** The figure a claim shows now: its settled due, else its bound figure, else its rate figure — no floor, no late charge (null: n/a). */
    private BigDecimal figure(String sheetId, Person person, Claim c) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isBound()) {
            return c.getStatedDue();
        }
        return rollup.rateFigure(sheetId, person, c);
    }
}
