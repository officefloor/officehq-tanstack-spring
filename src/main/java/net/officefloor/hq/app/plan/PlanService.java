package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** People's plans: adding one, and generating the DRAFT claims they call for. */
@Service
public class PlanService {

    private final PlanRepository plans;
    private final PlanClaimRepository planClaims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimService claimService;
    private final Audit audit;
    private final TransactionTemplate each;

    public PlanService(PlanRepository plans, PlanClaimRepository planClaims, PersonRepository people,
            SheetService sheets, ClaimService claimService, Audit audit, PlatformTransactionManager transactions) {
        this.plans = plans;
        this.planClaims = planClaims;
        this.people = people;
        this.sheets = sheets;
        this.claimService = claimService;
        this.audit = audit;
        this.each = new TransactionTemplate(transactions);
    }

    /** The sheet's plans in the order they were added. */
    @Transactional
    public List<Plan> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return plans.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** How many claims the plan has made so far. */
    @Transactional(readOnly = true)
    public long generated(long planId) {
        return planClaims.countByPlanId(planId);
    }

    /** Adds a plan for a person on the sheet; a blank start takes the sheet's today. Refused (409)
     *  when the end is before the start, or the interval is under 1 day. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, int every,
            LocalDate end) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = start != null ? start : today;
        if (every < 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan repeats every 1 day or more");
        }
        if (end.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's end may not be before its start");
        }
        Plan saved = plans.saveAndFlush(new Plan(sheetId, personId, amount.setScale(2), from, every, end));
        audit.recordChange("PLAN_ADDED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " amount=" + saved.getAmount().setScale(2).toPlainString() + " start=" + saved.getStart()
                + " every=" + saved.getEvery() + " end=" + saved.getEnd());
        return saved;
    }

    /** How many claims a generate made. */
    public record Result(int made) {}

    /**
     * For every plan on the sheet, in the order they were added, a DRAFT claim of the plan's amount,
     * dated the plan date with an empty note, for each plan date (the start, then every N days) up to
     * the plan's end and the sheet's today that has no claim from the plan yet. Each claim is added
     * as the claim form would, in its own change: a date the form refuses is skipped (writing
     * nothing) and tried again next time.
     */
    public Result generate(String sheetId, String user) {
        LocalDate today = sheets.today(sheetId, user);
        int made = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            LocalDate last = plan.getEnd().isBefore(today) ? plan.getEnd() : today;
            for (LocalDate d = plan.getStart(); !d.isAfter(last); d = d.plusDays(plan.getEvery())) {
                if (planClaims.existsByPlanIdAndDate(plan.getId(), d)) {
                    continue;
                }
                LocalDate date = d;
                try {
                    Boolean added = each.execute(status -> {
                        sheets.lock(sheetId, user);
                        // Checked again under the sheet's lock: another generate may have made it meanwhile.
                        if (planClaims.existsByPlanIdAndDate(plan.getId(), date)) {
                            return false;
                        }
                        Claim claim = claimService.add(sheetId, user, plan.getPersonId(), plan.getAmount(), date, "");
                        planClaims.saveAndFlush(new PlanClaim(plan.getId(), date, claim.getId()));
                        return true;
                    });
                    if (Boolean.TRUE.equals(added)) {
                        made++;
                    }
                } catch (ResponseStatusException | DataAccessException refused) {
                    // Skipped: tried again on the next generate.
                }
            }
        }
        return new Result(made);
    }
}
