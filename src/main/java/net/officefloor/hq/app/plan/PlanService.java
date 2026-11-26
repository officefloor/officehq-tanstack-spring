package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps each person's plans, and generates their claims: for every plan, in the order the plans
 * were added, a DRAFT claim with the plan's amount for each plan date up to its end and the sheet's
 * today that has none yet. Each claim is added by the claim form's rules in its own transaction; a
 * date the rules refuse is skipped, and tried again by the next generate.
 */
@Service
public class PlanService {

    /** A plan with how many claims it has made so far. */
    public record PlanWithCount(Plan plan, long generated, List<LocalDate> nextDates, boolean paused,
                                List<PlanChange> changes) {}

    /** How many of a plan's next dates are shown. */
    static final int NEXT_DATES = 5;

    /** The plan's next dates after the sheet's today (none while the sheet has no today). */
    static List<LocalDate> nextDates(Plan plan, LocalDate today, List<PlanPause> pauses) {
        return today == null ? List.of() : plan.nextDatesAfter(today, NEXT_DATES, pauses);
    }

    /** The plan's dates up to the sheet's today that no pause skips. */
    private List<LocalDate> dueDates(Plan plan, LocalDate today) {
        List<PlanPause> its = pauses.findByPlanId(plan.getId());
        return plan.datesUpTo(today).stream().filter(d -> its.stream().noneMatch(p -> p.skips(d))).toList();
    }

    private final PlanRepository plans;
    private final PlanClaimRepository made;
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimService claims;
    private final Audit audit;
    private final TransactionTemplate eachClaim;

    public PlanService(PlanRepository plans, PlanClaimRepository made, PlanPauseRepository pauses,
                       PlanChangeRepository changes,
                       PersonRepository people, SheetService sheets,
                       ClaimService claims, Audit audit, PlatformTransactionManager transactions) {
        this.plans = plans;
        this.made = made;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.sheets = sheets;
        this.claims = claims;
        this.audit = audit;
        this.eachClaim = new TransactionTemplate(transactions);
        this.eachClaim.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<PlanWithCount> list(String sheetId) {
        LocalDate today = sheets.today(sheetId);
        List<Plan> all = plans.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Long> counts = made.findByPlanIdIn(all.stream().map(Plan::getId).toList()).stream()
                .collect(Collectors.groupingBy(PlanClaim::getPlanId, Collectors.counting()));
        Map<Long, List<PlanPause>> paused = pauses.findByPlanIdIn(all.stream().map(Plan::getId).toList()).stream()
                .collect(Collectors.groupingBy(PlanPause::getPlanId));
        Map<Long, List<PlanChange>> changed = changes.findByPlanIdInOrderByIdAsc(all.stream().map(Plan::getId).toList())
                .stream().collect(Collectors.groupingBy(PlanChange::getPlanId));
        return all.stream().map(p -> {
            List<PlanPause> its = paused.getOrDefault(p.getId(), List.of());
            return new PlanWithCount(p, counts.getOrDefault(p.getId(), 0L), nextDates(p, today, its),
                    its.stream().anyMatch(PlanPause::isOpen), changed.getOrDefault(p.getId(), List.of()));
        }).toList();
    }

    /**
     * Adds a plan to the person, repeating every N days or monthly on a day of the month (exactly one
     * of the two); refused when its end is before its start.
     */
    @Transactional
    public PlanWithCount add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate start, Integer every,
                    Integer day, LocalDate end, String targetSheet) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if ((every == null) == (day == null)) {
            throw new BadPlanException("A plan repeats either every N days or on a day of the month");
        }
        if (every != null && every < 1) {
            throw new BadPlanException("A plan repeats every 1 day or more");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new BadPlanException("A plan's day of the month is 1 to 31");
        }
        if (end.isBefore(start)) {
            throw new BadPlanException("A plan's end may not be before its start");
        }
        String target = targetSheet == null || targetSheet.isBlank() ? null : targetSheet.strip();
        if (target != null && !sheets.descendants(sheetId).contains(target)) {
            throw new BadPlanException("A plan's sheet must be one of the sheet's descendants");
        }
        Plan fresh = new Plan(sheetId, personId, amount.setScale(2, RoundingMode.UNNECESSARY), start, every, day, end);
        fresh.setTargetSheetId(target);
        Plan saved = plans.saveAndFlush(fresh);
        audit.recordOnCommit("PLAN_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " amount=" + saved.getAmount().toPlainString()
                + " start=" + saved.getStart()
                + (saved.getDayOfMonth() != null ? " day=" + saved.getDayOfMonth() : " every=" + saved.getEveryDays())
                + " end=" + saved.getEnd()
                + (target != null ? " sheet=" + target : ""));
        return new PlanWithCount(saved, 0, nextDates(saved, sheets.today(sheetId), List.of()), false, List.of());
    }

    /**
     * Pauses (true) or resumes (false) the plan as of the sheet's today: its dates on or after the day
     * it was paused and before the day it is resumed are skipped. Pausing a paused plan, or resuming
     * one that is not paused, is refused.
     */
    @Transactional
    public PlanWithCount pause(String sheetId, String user, Long planId, boolean pause) {
        Plan plan = plans.findByIdAndSheetId(planId, sheetId)
                .orElseThrow(() -> new PlanNotFoundException(sheetId, planId));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, plan.getPersonId()));
        LocalDate today = sheets.today(sheetId);
        if (today == null) {
            throw new PlanPauseException("The sheet has no today");
        }
        java.util.Optional<PlanPause> open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId);
        if (pause) {
            if (open.isPresent()) {
                throw new PlanPauseException("The plan is already paused");
            }
            pauses.saveAndFlush(new PlanPause(planId, today));
        } else {
            PlanPause running = open.orElseThrow(() -> new PlanPauseException("The plan is not paused"));
            running.resume(today);
            pauses.saveAndFlush(running);
        }
        audit.recordOnCommit((pause ? "PLAN_PAUSED" : "PLAN_RESUMED") + " sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " start=" + plan.getStart());
        List<PlanPause> its = pauses.findByPlanId(planId);
        long count = made.findByPlanIdIn(List.of(planId)).size();
        return new PlanWithCount(plan, count, nextDates(plan, today, its), pause,
                changes.findByPlanIdInOrderByIdAsc(List.of(planId)));
    }

    /**
     * Changes the plan's amount as of the sheet's today: the claims generated from then on have the
     * new amount, and those already generated that are still DRAFT are edited to it (as the claim
     * form would, writing CLAIM_EDITED); the others keep theirs. Refused while the sheet has no today,
     * or when the claim form refuses one of those edits.
     */
    @Transactional
    public PlanWithCount changeAmount(String sheetId, String user, Long planId, BigDecimal amount) {
        Plan plan = plans.findByIdAndSheetId(planId, sheetId)
                .orElseThrow(() -> new PlanNotFoundException(sheetId, planId));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, plan.getPersonId()));
        LocalDate today = sheets.today(sheetId);
        if (today == null) {
            throw new BadPlanException("The sheet has no today");
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.UNNECESSARY);
        plan.changeAmount(scaled);
        plans.saveAndFlush(plan);
        changes.saveAndFlush(new PlanChange(planId, today, scaled));
        audit.recordOnCommit("PLAN_CHANGED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " start=" + plan.getStart()
                + " amount=" + scaled.toPlainString());
        // Its claims still DRAFT take the new amount, oldest made first; a refused edit refuses it all.
        made.findByPlanIdIn(List.of(planId)).stream()
                .sorted(java.util.Comparator.comparing(PlanClaim::getId))
                .forEach(c -> claims.changeDraftAmount(user, c.getClaimId(), scaled));
        List<PlanPause> its = pauses.findByPlanId(planId);
        long count = made.findByPlanIdIn(List.of(planId)).size();
        return new PlanWithCount(plan, count, nextDates(plan, today, its), its.stream().anyMatch(PlanPause::isOpen),
                changes.findByPlanIdInOrderByIdAsc(List.of(planId)));
    }

    /** Whether any plan on the sheet has a date due by the sheet's today with no claim made for it yet. */
    @Transactional(readOnly = true)
    public boolean hasPending(String sheetId) {
        LocalDate today = sheets.today(sheetId);
        if (today == null) {
            return false;
        }
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            if (claimant(sheetId, plan) == null) {
                continue;
            }
            for (LocalDate date : dueDates(plan, today)) {
                if (!made.existsByPlanIdAndDate(plan.getId(), date)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Makes the plans' claims due by the sheet's today; how many were made. */
    public int generate(String sheetId, String user) {
        LocalDate today = sheets.today(sheetId);
        if (today == null) {
            return 0;
        }
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            Long claimant = claimant(sheetId, plan);
            if (claimant == null) {
                continue;   // the person has left the sheet, or the plan's sheet has no one of that name
            }
            String on = plan.getTargetSheetId() != null ? plan.getTargetSheetId() : sheetId;
            for (LocalDate date : dueDates(plan, today)) {
                if (makeOne(on, claimant, user, plan, date)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * The id of the person the plan's claims are made for: the plan's own person, or, for a plan naming
     * another sheet, the person on that sheet with the same name; null when there is none.
     */
    private Long claimant(String sheetId, Plan plan) {
        Person own = people.findByIdAndSheetId(plan.getPersonId(), sheetId).orElse(null);
        if (own == null) {
            return null;
        }
        if (plan.getTargetSheetId() == null) {
            return own.getId();
        }
        return people.findBySheetIdAndNameIgnoreCase(plan.getTargetSheetId(), own.getName()).stream()
                .filter(p -> p.getName().equals(own.getName()))
                .map(Person::getId).findFirst().orElse(null);
    }

    /** Adds the plan's claim for one date in its own transaction: false when it has one, or it is refused. */
    private boolean makeOne(String sheetId, Long personId, String user, Plan plan, LocalDate date) {
        try {
            Boolean done = eachClaim.execute(status -> {
                if (made.existsByPlanIdAndDate(plan.getId(), date)) {
                    return false;
                }
                Claim claim = claims.add(sheetId, user, personId, plan.getAmount(), date, "", null);
                made.saveAndFlush(new PlanClaim(plan.getId(), date, claim.getId()));
                return true;
            });
            return Boolean.TRUE.equals(done);
        } catch (RuntimeException refused) {
            return false;   // the claim form refuses this date for now: tried again next time
        }
    }
}
