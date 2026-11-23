package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateService;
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
    public record Summary(long personId, int count, Statement last) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateService rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            RateService rates, SheetService sheets, Audit audit, RollupService rollup) {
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
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            Summary was = byPerson.get(s.getPersonId());
            byPerson.put(s.getPersonId(), new Summary(s.getPersonId(), was == null ? 1 : was.count() + 1, s));
        }
        return List.copyOf(byPerson.values());
    }

    /**
     * Take a statement for a person: record their due-total as it stands now and bind each of their
     * counting claims to the figure it has in that total; their other claims are left unbound.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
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
        Sheet sheet = sheets.load(sheetId, user);
        List<Claim> personClaims = claims.findBySheetIdAndPersonId(sheetId, personId);
        for (Claim c : personClaims) {
            // A claim deferred past the sheet's today is left unbound, like any claim that does not count.
            if (!person.counts(c) || c.isDeferredOn(today)) {
                c.unbind();
                continue;
            }
            BigDecimal figure = figure(c, rates.inForce(sheetId, person.gradeOn(c.getDate()), c.getDate()), sheet.floorOn(c.getDate()),
                    RollupService.rounding(Optional.of(sheet), c, personClaims));
            c.bind(figure);
            counted++;
            if (figure != null) {
                // The statement binds the figure; the late charge keeps following the sheet's today,
                // but the due-total recorded includes it as it stands now.
                total = total.add(figure).add(sheet.lateCharge(c, figure));
                anyFigure = true;
            }
        }
        BigDecimal dueTotal = rate.isEmpty() && !anyFigure ? null : sheet.capped(total);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, counted, today, user));
        claims.flush();
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** A counting claim's figure in its person's due-total now: a settled claim's frozen figure, else
     *  the figure the last statement bound it to, else (live: not settled, or settled with no figure) its amount at the grade's rate in force on the
     *  claim's date raised to the sheet's floor; null when it has none. */
    private static BigDecimal figure(Claim c, Optional<Rate> rate, BigDecimal floor, java.math.RoundingMode rounding) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        // A PENDING claim is not bound by a statement: it shows and totals its live figure.
        if (c.isStated() && c.getStatus() != ClaimStatus.PENDING) {
            return c.getStatedDue();
        }
        return rate.map(r -> r.dueOn(c.getAmount(), floor, rounding)).orElse(null);
    }
}
