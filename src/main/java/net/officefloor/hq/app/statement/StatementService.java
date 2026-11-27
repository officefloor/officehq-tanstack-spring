package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.history.SheetHistoryService;
import net.officefloor.hq.app.history.SheetState;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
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
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final SheetHistoryService history;

    public StatementService(StatementRepository statements, PersonRepository people, ClaimRepository claims,
            SheetService sheets, ApplicationEventPublisher events, RollupService rollup,
            SheetHistoryService history) {
        this.history = history;
        this.rollup = rollup;
        this.statements = statements;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.events = events;
    }

    /** Every statement on the sheet, oldest first. */
    @Transactional(readOnly = true)
    public List<Statement> list(String sheetId) {
        sheets.get(sheetId);
        return statements.findBySheetIdOrderByListSeqAscIdAsc(sheetId);
    }

    /**
     * Take a statement for the person: record their due-total now (held to the sheet's cap), bind each of their claims that
     * counts to the due it shows now (late charge included), and unbind each that does not.
     */
    @Transactional
    public Statement take(String sheetId, Long personId, String user) {
        return take(sheetId, personId, null, user);
    }

    /**
     * Take a statement for the person as of a date on or before the sheet's today (null: now). Their claims that
     * counted at the end of that date are bound to their figures as they stood then — every change made while the
     * sheet's today was on or before it counts, every later one does not, and the date stands in for the sheet's
     * today in every figure — and every other claim of theirs is unbound. The statement records that date and that
     * day's due-total (held to the cap in force then). Refused (422) for a date after the sheet's today, and (409)
     * when the person was not yet on the sheet then.
     */
    @Transactional
    public Statement take(String sheetId, Long personId, LocalDate asOf, String user) {
        return rollup.tracking(sheetId, user, () -> {
            LocalDate today = sheets.today(sheetId);
            if (asOf != null && asOf.isAfter(today)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "A statement cannot be taken as of a date after the sheet's today");
            }
            Person live = people.lockByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            List<Claim> mine = claims.findBySheetIdAndPersonId(sheetId, personId);
            LocalDate day = asOf == null ? today : asOf;
            RollupService.Book book;
            Person person;
            Map<Long, Claim> then;
            if (day.isBefore(today)) {
                SheetState.View view = history.asOf(sheetId, day).orElseThrow(StatementService::notYetOnSheet);
                person = view.person(personId).orElseThrow(StatementService::notYetOnSheet);
                book = view;
                then = view.claimsOf(personId);
            } else {
                person = live;
                book = rollup.live(sheetId);
                then = new LinkedHashMap<>();
                mine.forEach(c -> then.put(c.getId(), c));
            }
            // The parts of shared claims, as the screen shows them now (none on a day before today).
            RollupService.Parts parts = day.isBefore(today)
                    ? new RollupService.Parts(Map.of(), Map.of())
                    : rollup.parts(sheetId, people.findBySheetIdOrderByPositionAscIdAsc(sheetId),
                            claims.findBySheetIdOrderByIdDesc(sheetId), day);
            boolean anyFixed = false;
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            Map<Long, BigDecimal> bound = new HashMap<>();
            LocalDate latest = null;
            for (Map.Entry<Long, Claim> e : then.entrySet()) {
                Claim c = e.getValue();
                if (!RollupService.counts(person, c, day)) {
                    continue;
                }
                if (latest == null || c.getDate().isAfter(latest)) {
                    latest = c.getDate();
                }
                // The claim is bound to its due as shown on the day, late charge and floor included (a figure
                // already bound stays as it is); the total is those dues.
                BigDecimal shown = rollup.due(book, person, c);
                if (shown != null) {
                    // The holders' parts of a shared claim are left out of its own person's due-total.
                    total = total.add(shown.subtract(parts.given().getOrDefault(c.getId(), BigDecimal.ZERO)));
                }
                if (c.getSettledDue() != null || (c.isBound() && c.getStatedDue() != null)
                        || (shown != null && !c.getDate().isAfter(day))) {
                    // A fixed figure, or a figure at a grade the person had up to the day, keeps the total.
                    anyFixed = true;
                }
                bound.put(e.getKey(), shown);
            }
            for (BigDecimal part : parts.held().getOrDefault(personId, List.of())) {
                // A part of a claim shared with them is a figure that keeps the total.
                total = total.add(part);
                anyFixed = true;
            }
            for (Claim c : mine) {
                if (bound.containsKey(c.getId())) {
                    c.bind(true, bound.get(c.getId()));
                } else {
                    c.bind(false, null);
                }
            }
            claims.saveAll(mine);
            // As the screen shows it: n/a when the grade in force on the day has no rate in force then and no
            // counting claim keeps a fixed figure or has one dated up to the day.
            boolean rateThen = book.rateInForce(person.gradeOn(day), day).isPresent();
            String dueTotal = !rateThen && !anyFixed ? "n/a" : book.sheet().capped(total, day.isBefore(today) ? null : rollup.cutTotals(sheetId).get(personId), latest).toPlainString();
            Statement saved = statements.save(new Statement(sheetId, personId, day, dueTotal, bound.size(),
                    statements.nextListSeq()));
            List<String> fields = new ArrayList<>(List.of(
                    "name=" + live.getName(), "due-total=" + dueTotal, "claims=" + bound.size()));
            if (asOf != null) {
                fields.add("asof=" + asOf);
            }
            events.publishEvent(new AuditEvent("STATEMENT", sheetId, user.strip(), fields.toArray(String[]::new)));
            return saved;
        });
    }

    private static ResponseStatusException notYetOnSheet() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The person was not on the sheet on that date");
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
            Statement last = statements.findFirstBySheetIdAndPersonIdOrderByListSeqDescIdDesc(sheetId, personId)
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
}
