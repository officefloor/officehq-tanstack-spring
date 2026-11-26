package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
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
     * Take a statement for the person: record their due-total now, bind each of their claims that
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
                if (!counts(c)) {
                    c.bind(false, null);
                    continue;
                }
                counted++;
                BigDecimal figure = figure(sheetId, person, c);
                if (figure != null) {
                    total = total.add(figure);
                }
                if (c.getSettledDue() != null || (c.isStated() && c.getStatedDue() != null)) {
                    anyFixed = true;
                }
                c.bind(true, figure);
            }
            claims.saveAll(mine);
            // As the screen shows it: n/a when the grade has no rate in force today and no counting claim
            // keeps a fixed figure.
            boolean rateToday = rates.findInForce(sheetId, person.getGrade(), today).isPresent();
            String dueTotal = !rateToday && !anyFixed ? "n/a" : total.toPlainString();
            Statement saved = statements.save(new Statement(sheetId, personId, today, dueTotal, counted));
            events.publishEvent(new AuditEvent("STATEMENT", sheetId, user.strip(),
                    "name=" + person.getName(), "due-total=" + dueTotal, "claims=" + counted));
            return saved;
        });
    }

    private static boolean counts(Claim c) {
        return c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.SETTLED;
    }

    /** The figure a claim shows now: its settled due, else its bound figure, else its live due (null: n/a). */
    private BigDecimal figure(String sheetId, Person person, Claim c) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isStated()) {
            return c.getStatedDue();
        }
        return rates.findInForce(sheetId, person.getGrade(), c.getDate())
                .map(Rate::getPct)
                .map(pct -> c.getAmount().multiply(pct).movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN))
                .orElse(null);
    }
}
