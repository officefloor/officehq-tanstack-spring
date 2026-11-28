package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * People's plans. Generating makes, for every plan on the sheet in the order they were added, a DRAFT
 * claim with the plan's amount for every plan date (the start, then every N days; or monthly on a day
 * of the month, from the start's month, dates before the start left out) up to the end and
 * the sheet's today that has none yet, dated that day with an empty note, by the claim form's rules.
 * Each claim is made in its own transaction, so a date the form refuses changes nothing and is tried
 * again next time.
 */
@Service
public class PlanService {

    /** A plan with how many claims it has made so far. */
    public record PlanWithCount(Plan plan, long generated, List<LocalDate> nextDates) {
    }

    private final PlanRepository plans;
    private final PlanDateRepository dates;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final RoleService roles;
    private final Audit audit;
    private final TransactionTemplate transactions;

    public PlanService(PlanRepository plans, PlanDateRepository dates, PersonRepository people, ClaimService claims,
            SheetService sheets, RoleService roles, Audit audit, PlatformTransactionManager transactionManager) {
        this.plans = plans;
        this.dates = dates;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.roles = roles;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** The sheet's plans in the order they were added, each with how many claims it has made and its next five plan dates after the sheet's today. */
    @Transactional(readOnly = true)
    public List<PlanWithCount> list(String sheetId) {
        Map<Long, Long> counts = new HashMap<>();
        for (PlanDate d : dates.findBySheetId(sheetId)) {
            counts.merge(d.getPlanId(), 1L, Long::sum);
        }
        LocalDate today = sheets.today(sheetId);
        return plans.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> new PlanWithCount(p, counts.getOrDefault(p.getId(), 0L), p.datesAfter(today, 5))).toList();
    }

    /**
     * Add a plan to a person. A missing start takes the sheet's today; an end before the start, a
     * negative amount, an interval below 1, a day of the month outside 1 to 31, or not exactly one of
     * interval and day is refused (409).
     */
    @Transactional
    public Plan add(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String by) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = start != null ? start : sheets.today(sheetId);
        if (amount.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's amount cannot be negative");
        }
        if ((every == null) == (day == null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan repeats every N days or on a day of the month");
        }
        if (every != null && every < 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan repeats every 1 day or more");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's day of the month is 1 to 31");
        }
        if (end.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan cannot end before it starts");
        }
        Plan saved = plans.saveAndFlush(new Plan(sheetId, personId, amount, from, every, day, end));
        audit.change("PLAN_ADDED", sheetId, by, "name", person.getName(),
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "start", from, every != null ? "every" : "day", every != null ? every : day, "end", end);
        return saved;
    }

    /** Make the plans' due claims: how many were made (none for a viewer or an archived sheet). */
    public int generate(String sheetId, String by) {
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return 0;
        }
        LocalDate today = sheets.today(sheetId);
        int made = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            LocalDate last = plan.getEndDate().isBefore(today) ? plan.getEndDate() : today;
            for (LocalDate on : plan.datesUpTo(last)) {
                if (dates.existsByPlanIdAndOnDate(plan.getId(), on)) {
                    continue;
                }
                LocalDate day = on;
                try {
                    transactions.executeWithoutResult(tx -> {
                        Claim claim = claims.add(sheetId, plan.getPersonId(), plan.getAmount(), day, "", by);
                        dates.saveAndFlush(new PlanDate(sheetId, plan.getId(), day, claim.getId()));
                    });
                    made++;
                } catch (ResponseStatusException refused) {
                    // the claim form refuses this date: skipped, tried again next time
                }
            }
        }
        return made;
    }
}
