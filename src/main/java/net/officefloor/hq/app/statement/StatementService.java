package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatementService {

    private final StatementRepository statements;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, RoleService roles) {
        this.roles = roles;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /**
     * Takes a statement for the person: records their due-total now, binds each of their counting
     * claims to the figure it has now, and unbinds each of their claims that does not count.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
        Sheet sheet = sheets.load(sheetId, user);
        LocalDate today = sheet.getToday();
        // Locked until the transaction ends, so two statements for the person do not interleave.
        Person person = people.findForUpdate(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> own = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFigure = false;
        int count = 0;
        for (Claim claim : own) {
            // A held (or retired, from the retirement date) person's OPEN and PENDING claims count in no total, so the statement neither counts nor binds them.
            // A deferred claim counts in no total either, and is left unbound.
            if (!person.countsLive(claim, today) || claim.isDeferredOn(today)) {
                claim.setStated(false);
                claim.setStatedDue(null);
                continue;
            }
            RoundingMode rounding = sheet.roundingFor(Claim.roundingDate(claim, own));
            Optional<BigDecimal> figure = figure(sheetId, person, claim, rounding);
            if (figure.isPresent()) {
                anyFigure = true;
            }
            // The statement binds the rate figure; the late charge and the floor keep following the sheet's today.
            // A settled claim's due stays frozen.
            total = total.add(figure.map(f -> claim.getSettledDue() != null ? f
                    : sheet.liveDue(f, claim.getDate(), claim.getDueBy(), claim.getStatus().isOpen(),
                            claim.isCorrection(), rounding)).orElse(BigDecimal.ZERO));
            claim.setStated(true);
            claim.setStatedDue(figure.orElse(null));
            count++;
        }
        // As on screen: n/a when the grade in force today has no rate today, unless a counted claim has a figure.
        BigDecimal dueTotal = anyFigure || rates.findInForce(sheetId, person.gradeOn(today), today).isPresent()
                ? sheet.capped(total) : null;
        claims.saveAllAndFlush(own);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, today, dueTotal, count, user));
        audit.recordChange("STATEMENT sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString()) + " claims=" + count);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /**
     * A steward cancels the person's last statement: the claims it bound are live again (a figure bound by
     * an earlier statement is not restored), and the person's row shows the statement before it, if any.
     * Refuses (409) anyone but a steward, and a person with no statement.
     */
    @Transactional
    public void cancelLast(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may cancel a statement");
        }
        Person person = people.findForUpdate(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Statement last = statements.findFirstBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the person has no statement"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        // Each statement rebinds or unbinds every claim of its person, so the claims bound now are the ones
        // the last statement bound.
        List<Claim> own = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        for (Claim claim : own) {
            claim.setStated(false);
            claim.setStatedDue(null);
        }
        claims.saveAllAndFlush(own);
        statements.delete(last);
        statements.flush();
        audit.recordChange("STATEMENT_CANCELLED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " due-total=" + (last.getDueTotal() == null ? "n/a" : last.getDueTotal().toPlainString()));
        rollup.recordMoves(sheetId, user, before);
    }

    /** A claim's figure now: fixed when settled, bound when stated (unless PENDING), else live at its grade's rate in
     *  force on its date (empty: n/a). */
    private Optional<BigDecimal> figure(String sheetId, Person person, Claim claim,
            RoundingMode rounding) {
        if (claim.getSettledDue() != null) {
            return Optional.of(claim.getSettledDue());
        }
        // A PENDING claim is not bound by an earlier statement: it has its live figure.
        if (claim.isStated() && claim.getStatus() != ClaimStatus.PENDING) {
            return Optional.ofNullable(claim.getStatedDue());
        }
        return rates.findInForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate())
                .map(Rate::getPct)
                .map(pct -> Sheet.rateFigure(claim.getAmount(), pct, rounding));
    }
}
