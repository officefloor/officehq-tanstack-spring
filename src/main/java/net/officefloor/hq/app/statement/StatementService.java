package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatementService {

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateService rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            RateService rates, SheetService sheets, Audit audit, RollupService rollup, RoleService roles) {
        this.roles = roles;
        this.rollup = rollup;
        this.statements = statements;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The statements taken on a sheet, in the order they were taken. */
    @Transactional(readOnly = true)
    public List<Statement> list(String sheetId) {
        return statements.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Take a statement of a person: record their due-total now, bind each of their claims that counts
     * to the figure it has now, and leave each one that does not count unbound (live again).
     */
    @Transactional
    public Statement take(String sheetId, Long personId, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        List<Claim> counted = mine.stream().filter(c -> RollupService.counts(person, c, today)).toList();
        List<BigDecimal> figures = counted.stream().map(c -> figure(sheetId, person, c)).toList();
        // the statement binds each rate figure (unfloored); the late charge and the floor on top are
        // never bound and follow today
        RollupService.Late late = rollup.late(sheetId);
        List<BigDecimal> shown = counted.stream().map(c -> c.getSettledDue() != null ? c.getSettledDue()
                : late.due(c, figures.get(counted.indexOf(c)))).toList();

        // the due-total as the screen shows it: n/a when the grade has no rate today and no counted
        // claim keeps a fixed figure; else the figures there are, added up
        boolean noRateToday = rates.inForce(sheetId, person.gradeOn(today), today).isEmpty();
        // (or a figure at a grade the person had on the claim's date other than today's, or a figure
        // dated up to today, at a rate that has since ended)
        String gradeToday = person.gradeOn(today);
        boolean anyFixed = counted.stream().anyMatch(c -> fixed(c) != null
                || ((!Objects.equals(person.gradeOn(c.getDate()), gradeToday) || !c.getDate().isAfter(today))
                        && figures.get(counted.indexOf(c)) != null));
        BigDecimal dueTotal = noRateToday && !anyFixed ? null
                : shown.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        dueTotal = RollupService.capped(rollup.cap(sheetId), dueTotal);

        for (Claim c : mine) {
            if (RollupService.counts(person, c, today)) {
                c.bind(figures.get(counted.indexOf(c)));
            } else {
                c.unbind();
            }
        }
        claims.saveAllAndFlush(mine);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, counted.size(), today));
        audit.change("STATEMENT", sheetId, by, "name", person.getName(),
                "due-total", dueTotal == null ? "n/a" : dueTotal.toPlainString(), "claims", counted.size());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Cancel a person's last statement (a steward only, 403 otherwise; 409 when the person has no
     * statement). The claims it bound are live again — a figure an earlier statement bound is not
     * restored — and the row shows the statement before it, if any.
     */
    @Transactional
    public Statement cancel(String sheetId, Long personId, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may cancel a statement");
        }
        Statement last = statements.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the person has no statement"));
        // the last statement bound every claim of the person that is stated now
        List<Claim> bound = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId).stream()
                .filter(Claim::isStated).toList();
        bound.forEach(Claim::unbind);
        claims.saveAllAndFlush(bound);
        statements.delete(last);
        statements.flush();
        audit.change("STATEMENT_CANCELLED", sheetId, by, "name", person.getName(),
                "due-total", last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString());
        rollup.report(sheetId, by, before);
        return last;
    }

    /** The figure a claim keeps whatever rates do: settled, else bound by a statement; none if live. */
    private static BigDecimal fixed(Claim c) {
        return c.getSettledDue() != null ? c.getSettledDue() : c.isBound() ? c.getStatedDue() : null;
    }

    /** The due figure a claim shows now (none: n/a). */
    private BigDecimal figure(String sheetId, Person person, Claim c) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isBound()) {
            return c.getStatedDue();
        }
        RoundingMode rounding = rollup.late(sheetId).rounding(rollup.roundOn(sheetId, c));
        return rates.dueOn(sheetId, person.gradeOn(c.getDate()), c.getAmount(), c.getDate(), rounding);
    }
}
