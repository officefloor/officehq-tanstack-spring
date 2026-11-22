package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Plans: a person's recurring claims, made as DRAFT claims by the generate action. */
@Service
public class PlanService {

    /** A plan with how many claims it has made so far. */
    public record PlanCount(Plan plan, long generated, List<LocalDate> nextDates) {
    }

    /** How many of a plan's next dates are shown. */
    public static final int NEXT_DATES = 5;

    private final PlanRepository plans;
    private final PlanMadeRepository made;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimService claims;
    private final RollupService rollup;
    private final Audit audit;
    private final AccessService access;

    public PlanService(PlanRepository plans, PlanMadeRepository made, PersonRepository people, SheetService sheets,
            ClaimService claims, RollupService rollup, Audit audit, AccessService access) {
        this.access = access;
        this.plans = plans;
        this.made = made;
        this.people = people;
        this.sheets = sheets;
        this.claims = claims;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** The sheet's plans in the order added, each with how many claims it has made. */
    @Transactional(readOnly = true)
    public List<PlanCount> list(String sheet) {
        LocalDate today = sheets.today(sheet); // refuses an unknown sheet
        List<Plan> all = plans.findBySheetIdOrderByIdAsc(sheet);
        Map<Long, Long> counts = made.findByPlanIdIn(all.stream().map(Plan::getId).toList()).stream()
                .collect(Collectors.groupingBy(PlanMade::getPlanId, Collectors.counting()));
        return all.stream().map(p -> new PlanCount(p, counts.getOrDefault(p.getId(), 0L),
                p.datesAfter(today, NEXT_DATES))).toList();
    }

    /** The plan's next dates after the sheet's today. */
    @Transactional(readOnly = true)
    public List<LocalDate> nextDates(String sheet, Plan plan) {
        return plan.datesAfter(sheets.today(sheet), NEXT_DATES);
    }

    /** Adds a plan to the person, writing PLAN_ADDED; refused when the end is before the start, the
     *  amount is negative or has more than two decimals, or it has not exactly one of an interval
     *  (1 or more) and a day of the month (1 to 31). */
    @Transactional
    public Plan add(String sheet, String user, Long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end) {
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new PlanRefusedException("A plan's amount is 0.00 or more, with at most two decimals");
        }
        if ((every == null) == (day == null)) {
            throw new PlanRefusedException("A plan repeats either every N days or on a day of the month");
        }
        if (every != null && every < 1) {
            throw new PlanRefusedException("A plan repeats every 1 day or more");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new PlanRefusedException("A plan's day of the month is 1 to 31");
        }
        if (end.isBefore(start)) {
            throw new PlanRefusedException("A plan's end may not be before its start");
        }
        BigDecimal money = amount.setScale(2);
        Plan saved = plans.saveAndFlush(new Plan(sheet, personId, money, start, every, day, end));
        audit.recordOnCommit("PLAN_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " amount=" + money.toPlainString() + " start=" + start + (day != null ? " day=" + day : " every=" + every) + " end=" + end);
        return saved;
    }

    /**
     * For every plan on the sheet in the order added, makes a DRAFT claim of the plan's amount, dated
     * that day with an empty note, for every plan date up to the plan's end and the sheet's today
     * that has none yet. Each claim is added by the claim form's rules, as its own change: a date the
     * form refuses is skipped (and tried again next time). Answers how many were made.
     */
    public int generate(String sheet, String user) {
        LocalDate today = sheets.today(sheet);
        if (sheets.archived(sheet) || access.isViewer(sheet, user)) {
            return 0; // a viewer makes nothing; nothing is made on an archived sheet
        }
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheet)) {
            for (LocalDate on : plan.datesUpTo(today)) {
                if (made.existsByPlanIdAndOn(plan.getId(), on)) {
                    continue;
                }
                try {
                    boolean added = rollup.change(sheet, user, () -> {
                        if (made.existsByPlanIdAndOn(plan.getId(), on)) {
                            return false; // made meanwhile by another generate
                        }
                        Claim claim = claims.add(sheet, user, plan.getPersonId(), plan.getAmount(), on, "", null);
                        made.saveAndFlush(new PlanMade(plan.getId(), on, claim.getId()));
                        return true;
                    });
                    if (added) {
                        count++;
                    }
                } catch (RuntimeException refused) {
                    // the claim form refuses this date now: skipped, tried again next time
                }
            }
        }
        return count;
    }
}
