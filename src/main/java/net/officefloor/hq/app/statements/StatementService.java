package net.officefloor.hq.app.statements;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final AsOfStore asOfStore;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
                            ClaimService claimService, RateRepository rates, SheetService sheets,
                            Rollup rollup, DatedSettings settings, ApplicationEventPublisher events,
                            SettingService roles, AsOfStore asOfStore) {
        this.asOfStore = asOfStore;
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
        return statements.findBySheetIdOrderByPlaceAscIdAsc(sheetId);
    }

    /** Take a statement for the person now. */
    @Transactional
    public Statement take(String sheetId, String user, long personId) {
        return take(sheetId, user, personId, null);
    }

    /**
     * Take a statement for the person, as of {@code asOf} (null: now) — a date on or before the sheet's today, which
     * stands in for the sheet's today in every figure, and before which only the changes made while the sheet's today
     * was on or before it count ({@link AsOfStore}). Record their due-total then — the sum of the figures of their
     * claims that counted then (held to the sheet's cap then), n/a when the grade in force then has no rate then and
     * none of those claims has a figure — and bind every claim of theirs that counted then (an OPEN claim of a person
     * on hold does not) to the due it showed then, late charge included; every other claim of theirs is unbound (live again). Refused (409,
     * nothing written) when {@code asOf} is after the sheet's today, or the person was not on the sheet at the end of it.
     */
    @Transactional
    public Statement take(String sheetId, String user, long personId, LocalDate asOf) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        if (asOf != null && asOf.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a statement is taken as of a date on or before today");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);

        // the sheet the statement is taken from: as it is now, or as it stood at the end of the as-of date
        ClaimFigures.Book book;
        Person then;
        List<AsOfStore.Held> theirs;
        // every claim on the sheet then, and the people by id: for the parts this person holds of others' claims
        List<Claim> everyClaim;
        Map<Long, Person> everyone = new HashMap<>();
        if (asOf == null || asOf.equals(today)) {
            book = claimService.live(sheetId);
            then = person;
            theirs = mine.stream().map(c -> new AsOfStore.Held(c.getId(), c)).toList();
            everyClaim = claims.findBySheetIdOrderByIdDesc(sheetId);
            people.findBySheetIdOrderByPositionAscIdAsc(sheetId).forEach(p -> everyone.put(p.getId(), p));
        } else {
            AsOfStore.State state = asOfStore.at(sheetId, asOf);
            book = state.book();
            then = state.people().get(personId);
            if (then == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the person was not on the sheet then");
            }
            theirs = state.claims().stream().filter(h -> h.claim().getPersonId() == personId).toList();
            everyClaim = state.claims().stream().map(AsOfStore.Held::claim).toList();
            everyone.putAll(state.people());
        }
        LocalDate on = book.today();

        // each claim that counted then: its figure (late charge and all) to the total, and the figure under it to bind
        boolean rateThen = book.rateInForce(then.gradeOn(on), on).isPresent();
        boolean anyFigure = false;
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        Map<Long, BigDecimal> bound = new HashMap<>();
        // the cap is the one in force on the date of their latest claim that counted then
        LocalDate latest = null;
        for (AsOfStore.Held h : theirs) {
            if (!ClaimFigures.countsLive(then, h.claim(), on)) continue;
            if (latest == null || h.claim().getDate().isAfter(latest)) latest = h.claim().getDate();
            // each claim is bound to its due as shown then, late charge and all, so its late charge no longer follows
            // the sheet's today (a claim already bound keeps the figure it was bound to)
            BigDecimal due = ClaimFigures.figureOf(book, then, h.claim());
            if (due != null) {
                // their part: the claim's due less the parts of the people it is shared with
                total = total.add(ClaimFigures.partFor(book, everyone::get, h.claim(), personId, due));
                anyFigure = true;
            }
            bound.put(h.id(), due);
        }
        // the parts this person holds of other people's claims, counted as those claims count for their own person
        // (such a claim is bound by its own person's statement, not by this one)
        for (Claim c : everyClaim) {
            if (c.getPersonId() == personId || c.getShares().isEmpty()) continue;
            if (c.getShares().stream().noneMatch(s -> s.getPersonId() == personId)) continue;
            Person owner = everyone.get(c.getPersonId());
            if (owner == null || !ClaimFigures.countsLive(owner, c, on)) continue;
            BigDecimal part = ClaimFigures.partFor(book, everyone::get, c, personId, ClaimFigures.figureOf(book, owner, c));
            if (part == null) continue;
            total = total.add(part);
            anyFigure = true;
        }
        for (Claim c : mine) {
            if (bound.containsKey(c.getId())) c.bind(true, bound.get(c.getId()));
            else c.bind(false, null);
        }
        // the due-total is held to the cap (in force on their latest counted claim's date) less the person's cut total
        // (an n/a one is not capped)
        BigDecimal dueTotal = Setting.capped(rateThen || anyFigure ? total : null,
                latest == null ? java.util.Optional.empty() : Setting.capOf(book.dated(Setting.CAP, latest)),
                rollup.cutTotals(sheetId).get(personId));
        claims.saveAllAndFlush(mine);
        Statement saved = statements.saveAndFlush(
                new Statement(sheetId, personId, today, dueTotal, bound.size(), user, asOf));
        events.publishEvent(new StatementTaken(sheetId, user, person.getName(),
                dueTotal == null ? "n/a" : dueTotal.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), bound.size(),
                asOf));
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
        Statement last = statements.findFirstBySheetIdAndPersonIdOrderByPlaceDescIdDesc(sheetId, personId)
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
