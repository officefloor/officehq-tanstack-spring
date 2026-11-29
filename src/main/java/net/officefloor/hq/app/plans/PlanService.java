package net.officefloor.hq.app.plans;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** People's plans, and the DRAFT claims generated from them. */
@Service
public class PlanService {

    private final PlanRepository plans;
    private final PlanClaimRepository made;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final SettingService settings;
    private final TransactionTemplate eachClaim;

    public PlanService(PlanRepository plans, PlanClaimRepository made, PersonRepository people, ClaimService claims,
                       SheetService sheets, ApplicationEventPublisher events, PlatformTransactionManager tx,
                       SettingService settings) {
        this.settings = settings;
        this.plans = plans;
        this.made = made;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.events = events;
        this.eachClaim = new TransactionTemplate(tx);
        this.eachClaim.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** A plan as listed: the plan, how many claims it has made so far, and its next dates after the sheet's today. */
    public record Listed(Plan plan, int generated, List<LocalDate> nextDates) {}

    /** How many next dates a listed plan shows. */
    static final int NEXT_DATES = 5;

    /** The sheet's plans, in the order they were added, each with how many claims it has made. */
    @Transactional(readOnly = true)
    public List<Listed> list(String sheetId) {
        List<Plan> all = plans.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Integer> counts = new HashMap<>();
        for (PlanClaim c : made.findByPlanIdIn(all.stream().map(Plan::getId).toList())) {
            counts.merge(c.getPlanId(), 1, Integer::sum);
        }
        LocalDate today = sheets.today(sheetId);
        return all.stream().map(p -> new Listed(p, counts.getOrDefault(p.getId(), 0),
                p.datesAfter(today, NEXT_DATES))).toList();
    }

    /** A plan's next dates: the first few plan dates after the sheet's today and on or before its end. */
    @Transactional(readOnly = true)
    public List<LocalDate> nextDates(String sheetId, Plan plan) {
        return plan.datesAfter(sheets.today(sheetId), NEXT_DATES);
    }

    /** Add a plan to a person on the sheet, either every N days or monthly on a day of the month; a blank start takes
     *  the sheet's today. Refused (400, nothing written) when both or neither of the interval and the day are given,
     *  the interval is below 1, the day is not 1 to 31, or the end is before the start; 404 when the person is not on
     *  the sheet. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, Integer every,
                    Integer day, LocalDate end) {
        sheets.load(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = start == null ? sheets.today(sheetId) : start;
        if ((every == null) == (day == null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "give either every N days or a day of the month");
        if (every != null && every < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "every must be at least 1 day");
        if (day != null && (day < 1 || day > 31))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the day of the month must be 1 to 31");
        if (end.isBefore(from)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the end is before the start");
        Plan saved = plans.saveAndFlush(new Plan(sheetId, personId, amount, from, every, day, end));
        events.publishEvent(PlanChanged.added(user, person.getName(), saved));
        return saved;
    }

    /** For every plan on the sheet, in the order they were added, a DRAFT claim of the plan's amount, dated that day
     *  with an empty note, for every plan date up to its end and the sheet's today that has none yet. Each claim is
     *  added by the claim form's rules in its own transaction: a date the form refuses is skipped (nothing written)
     *  and tried again next time. How many were made. */
    public int generate(String sheetId, String user) {
        // a viewer's press goes through with nothing made
        if (!settings.roleOf(sheetId, user).mayChange()) return 0;
        LocalDate today = sheets.today(sheetId);
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            for (LocalDate on : plan.datesUpTo(today)) {
                if (made.existsByPlanIdAndOnDate(plan.getId(), on)) continue;
                if (makeOne(sheetId, user, plan, on)) count++;
            }
        }
        return count;
    }

    private boolean makeOne(String sheetId, String user, Plan plan, LocalDate on) {
        try {
            return Boolean.TRUE.equals(eachClaim.execute(status -> {
                if (made.existsByPlanIdAndOnDate(plan.getId(), on)) return false;
                Claim claim = claims.add(sheetId, user, plan.getPersonId(), plan.getAmount(), on.toString(), "", null, null);
                made.saveAndFlush(new PlanClaim(plan.getId(), on, claim.getId()));
                return true;
            }));
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            return false;   // refused by the claim form's rules, or made meanwhile by another press: skipped
        }
    }
}
