package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.Settings;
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
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final HistoryService history;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            SheetService sheets, Audit audit, RollupService rollup, RoleService roles, HistoryService history) {
        this.history = history;
        this.roles = roles;
        this.rollup = rollup;
        this.statements = statements;
        this.claims = claims;
        this.people = people;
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
        return take(sheetId, personId, by, null);
    }

    /**
     * Take a statement of a person as of a date on or before the sheet's today (none: now). The
     * sheet as it stood at the end of that date — every change made while the sheet's today was on or
     * before it, none made later — gives the claims that counted then and their figures then, that date
     * standing in for the sheet's today in every figure; each of those claims is bound to its figure
     * then, and every other claim of the person is left unbound. Refused (409) for a date after the
     * sheet's today, or one before the person was on the sheet.
     */
    @Transactional
    public Statement take(String sheetId, Long personId, String by, LocalDate asOf) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        if (asOf != null && asOf.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the date is after the sheet's today");
        }
        RollupService.Stated stated = asOf == null || !asOf.isBefore(today)
                ? rollup.stated(sheetId, person)
                : statedAsOf(sheetId, personId, asOf);
        List<Long> counted = stated.counted().stream().map(Claim::getId).toList();

        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        for (Claim c : mine) {
            int at = counted.indexOf(c.getId());
            if (at >= 0) {
                c.bind(stated.figures().get(at));
            } else {
                c.unbind();
            }
        }
        claims.saveAllAndFlush(mine);
        BigDecimal dueTotal = stated.dueTotal();
        int count = stated.counted().size();
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, count, today, asOf));
        List<Object> fields = new ArrayList<>(List.of("name", person.getName(),
                "due-total", dueTotal == null ? "n/a" : dueTotal.toPlainString(), "claims", count));
        if (asOf != null) {
            fields.addAll(List.of("asof", asOf));
        }
        audit.change("STATEMENT", sheetId, by, fields.toArray());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** A statement of the person from the sheet as it stood at the end of a date before its today. */
    private RollupService.Stated statedAsOf(String sheetId, Long personId, LocalDate asOf) {
        HistoryService.State then = history.asOf(sheetId, asOf).orElse(null);
        Person person = then == null ? null
                : then.people().stream().filter(p -> p.getId().equals(personId)).findFirst().orElse(null);
        if (person == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person was not on the sheet then");
        }
        RollupService.Late late = new RollupService.Late(new Settings(then.settings()), asOf,
                then.sheet().getPolicyDate() != null ? then.sheet().getPolicyDate() : asOf);
        List<Rate> chain = new ArrayList<>(then.rates());
        chain.addAll(rollup.ancestorRates(sheetId, asOf));
        return RollupService.stated(person, then.claims(), chain, late);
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
}
