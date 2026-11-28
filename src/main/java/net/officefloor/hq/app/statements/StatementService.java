package net.officefloor.hq.app.statements;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimFigures;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.rates.RateRepository;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.DatedSettings;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StatementService {

    private final StatementRepository statements;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Rollup rollup;
    private final DatedSettings settings;
    private final ApplicationEventPublisher events;
    private final SettingService roles;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
                            ClaimService claimService, RateRepository rates, SheetService sheets,
                            Rollup rollup, DatedSettings settings, ApplicationEventPublisher events,
                            SettingService roles) {
        this.roles = roles;
        this.settings = settings;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.claimService = claimService;
        this.rates = rates;
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet's statements, oldest first. */
    @Transactional(readOnly = true)
    public List<Statement> list(String sheetId) {
        return statements.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Take a statement for the person: record their due-total now — the sum of their counted claims' figures (held to the sheet's cap), n/a when
     * the grade in force on the sheet's today has no rate then and none of those claims has a figure (a fixed one, or a
     * live one at a grade dated before) — and bind every claim
     * of theirs that counts (an OPEN claim of a person on hold does not) to the figure it has now; a claim that does not count is unbound (live again).
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        List<Claim> counted = mine.stream().filter(c -> ClaimFigures.countsLive(person, c, today)).toList();

        boolean rateToday = rates.inForce(sheetId, person.gradeOn(today), today).isPresent();
        boolean anyFigure = false;
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Claim c : mine) {
            if (ClaimFigures.countsLive(person, c, today)) {
                // the total counts each claim's due now, late charge and all; the claim is bound only to the
                // figure under it, so its late charge keeps following the sheet's today
                BigDecimal due = claimService.figureOf(sheetId, person, c);
                if (due != null) {
                    total = total.add(due);
                    anyFigure = true;
                }
                c.bind(true, claimService.boundFigureOf(sheetId, person, c));
            } else {
                c.bind(false, null);
            }
        }
        // the due-total is held to the sheet's cap (an n/a one is not capped)
        BigDecimal dueTotal = Setting.capped(rateToday || anyFigure ? total : null,
                Setting.capOf(settings.today(sheetId, Setting.CAP)));
        claims.saveAllAndFlush(mine);
        Statement saved = statements.saveAndFlush(new Statement(sheetId, personId, today, dueTotal, counted.size(), user));
        events.publishEvent(new StatementTaken(sheetId, user, person.getName(),
                dueTotal == null ? "n/a" : dueTotal.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), counted.size()));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /**
     * A steward cancels the person's last statement: it is removed, and the claims it bound are live again (a figure
     * a statement before it bound is not restored). Refused (403, nothing written) when the user is not a steward;
     * (409) when the person has no statement.
     */
    @Transactional
    public Statement cancel(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward cancels a statement");
        }
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Statement last = statements.findFirstBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no statement to cancel"));
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> bound = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId).stream()
                .filter(Claim::isStated).toList();
        bound.forEach(c -> c.bind(false, null));
        claims.saveAllAndFlush(bound);
        statements.delete(last);
        statements.flush();
        events.publishEvent(new StatementCancelled(sheetId, user, person.getName(),
                last.getDueTotal() == null ? "n/a" : last.getDueTotal().setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
        rollup.audit(sheetId, user, before);
        return last;
    }
}
