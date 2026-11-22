package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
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
    public record PlanCount(Plan plan, long generated, List<LocalDate> nextDates, boolean paused,
            List<String> changes) {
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
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;

    public PlanService(PlanRepository plans, PlanMadeRepository made, PersonRepository people, SheetService sheets,
            ClaimService claims, RollupService rollup, Audit audit, AccessService access, PlanPauseRepository pauses,
            PlanChangeRepository changes) {
        this.changes = changes;
        this.access = access;
        this.pauses = pauses;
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
        Map<Long, List<PlanPause>> paused = pauses.findByPlanIdIn(all.stream().map(Plan::getId).toList()).stream()
                .collect(Collectors.groupingBy(PlanPause::getPlanId));
        Map<Long, List<String>> changed = changes.findByPlanIdInOrderByIdAsc(all.stream().map(Plan::getId).toList())
                .stream().collect(Collectors.groupingBy(PlanChange::getPlanId,
                        Collectors.mapping(PlanChange::line, Collectors.toList())));
        return all.stream().map(p -> {
            List<PlanPause> mine = paused.getOrDefault(p.getId(), List.of());
            return new PlanCount(p, counts.getOrDefault(p.getId(), 0L),
                    p.datesAfter(today, NEXT_DATES, d -> skips(mine, d)), mine.stream().anyMatch(PlanPause::isOpen),
                    changed.getOrDefault(p.getId(), List.of()));
        }).toList();
    }

    /** The plan's next dates after the sheet's today, leaving out those its pauses skip. */
    @Transactional(readOnly = true)
    public List<LocalDate> nextDates(String sheet, Plan plan) {
        List<PlanPause> mine = pauses.findByPlanId(plan.getId());
        return plan.datesAfter(sheets.today(sheet), NEXT_DATES, d -> skips(mine, d));
    }

    /** The plan as shown: its made count, next dates and whether it is paused. */
    @Transactional(readOnly = true)
    public PlanCount view(String sheet, Plan plan) {
        long generated = made.findByPlanIdIn(List.of(plan.getId())).size();
        boolean paused = pauses.findFirstByPlanIdAndResumedOnIsNull(plan.getId()).isPresent();
        List<String> lines = changes.findByPlanIdInOrderByIdAsc(List.of(plan.getId())).stream()
                .map(PlanChange::line).toList();
        return new PlanCount(plan, generated, nextDates(sheet, plan), paused, lines);
    }

    private static boolean skips(List<PlanPause> pauses, LocalDate date) {
        return pauses.stream().anyMatch(p -> p.skips(date));
    }

    /** Pauses the plan from the sheet's today, writing PLAN_PAUSED; refused when it is paused already. */
    @Transactional
    public Plan pause(String sheet, String user, Long planId) {
        LocalDate today = sheets.today(sheet);
        Plan plan = plans.findForUpdate(planId, sheet).orElseThrow(() -> new PlanNotFoundException(sheet, planId));
        if (pauses.findFirstByPlanIdAndResumedOnIsNull(planId).isPresent()) {
            throw new PlanRefusedException("This plan is paused already");
        }
        pauses.saveAndFlush(new PlanPause(planId, today));
        audit.recordOnCommit("PLAN_PAUSED sheet=" + sheet + " by=" + user.strip() + " name=" + personName(sheet, plan)
                + " start=" + plan.getStart());
        return plan;
    }

    /** Resumes the paused plan from the sheet's today, writing PLAN_RESUMED; refused when it is not paused. */
    @Transactional
    public Plan resume(String sheet, String user, Long planId) {
        LocalDate today = sheets.today(sheet);
        Plan plan = plans.findForUpdate(planId, sheet).orElseThrow(() -> new PlanNotFoundException(sheet, planId));
        PlanPause open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId)
                .orElseThrow(() -> new PlanRefusedException("This plan is not paused"));
        // the sheet's today may have been set back before the pause day: then the pause skips nothing
        open.resume(today.isBefore(open.getPausedOn()) ? open.getPausedOn() : today);
        pauses.saveAndFlush(open);
        audit.recordOnCommit("PLAN_RESUMED sheet=" + sheet + " by=" + user.strip() + " name=" + personName(sheet, plan)
                + " start=" + plan.getStart());
        return plan;
    }

    /** Changes the plan's amount from the sheet's today on, writing PLAN_CHANGED: the claims generated
     *  from then on carry the new amount, those made already keep theirs. Refused when the amount is
     *  negative or has more than two decimals. */
    @Transactional
    public Plan changeAmount(String sheet, String user, Long planId, BigDecimal amount) {
        LocalDate today = sheets.today(sheet);
        Plan plan = plans.findForUpdate(planId, sheet).orElseThrow(() -> new PlanNotFoundException(sheet, planId));
        if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new PlanRefusedException("A plan's amount is 0.00 or more, with at most two decimals");
        }
        BigDecimal money = amount.setScale(2);
        plan.changeAmount(money);
        plans.saveAndFlush(plan);
        changes.saveAndFlush(new PlanChange(planId, today, money));
        audit.recordOnCommit("PLAN_CHANGED sheet=" + sheet + " by=" + user.strip() + " name=" + personName(sheet, plan)
                + " start=" + plan.getStart() + " amount=" + money.toPlainString());
        return plan;
    }

    /** The sheet's plan; refused when the sheet has no such plan. */
    @Transactional(readOnly = true)
    public Plan require(String sheet, Long planId) {
        return plans.findById(planId).filter(p -> p.getSheetId().equals(sheet))
                .orElseThrow(() -> new PlanNotFoundException(sheet, planId));
    }

    /**
     * Gives the plan's amount to the claims it generated that are still DRAFT, each edited as the
     * claim form would (amount only; date, note, correction, reference and tags kept), writing
     * CLAIM_EDITED, as its own change on the sheet the claim is on. A claim in any other status keeps
     * its amount; one the claim form refuses to edit now (locked by another user, in a closed period,
     * taking its amount from lines) is left as it is. Answers how many were edited.
     */
    public int reachDrafts(String sheet, String user, Long planId) {
        BigDecimal amount = require(sheet, planId).getAmount();
        List<PlanMade> mine = made.findByPlanIdIn(List.of(planId)).stream()
                .sorted(java.util.Comparator.comparing(PlanMade::getOn)).toList();
        int count = 0;
        for (PlanMade m : mine) {
            Optional<Claim> found = claims.find(m.getClaimId());
            if (found.isEmpty() || found.get().getStatus() != ClaimStatus.DRAFT
                    || found.get().getAmount().compareTo(amount) == 0) {
                continue;
            }
            Claim c = found.get();
            try {
                rollup.change(c.getSheetId(), user, () -> claims.update(c.getSheetId(), user, c.getPersonId(),
                        c.getId(), amount, c.getDate(), c.getNote(), c.getCorrects(), c.getRef(), null));
                count++;
            } catch (RuntimeException refused) {
                // the claim form refuses this edit now: the claim keeps its amount
            }
        }
        return count;
    }

    private String personName(String sheet, Plan plan) {
        return people.findByIdAndSheetId(plan.getPersonId(), sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, plan.getPersonId())).getName();
    }

    /** Adds a plan to the person, writing PLAN_ADDED; refused when the end is before the start, the
     *  amount is negative or has more than two decimals, or it has not exactly one of an interval
     *  (1 or more) and a day of the month (1 to 31), or it names a sheet that is not one of the
     *  sheet's descendants. */
    @Transactional
    public Plan add(String sheet, String user, Long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end, String target) {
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
        String onto = target == null || target.isBlank() ? null : target.strip();
        if (onto != null && !descendants(sheet).contains(onto)) {
            throw new PlanRefusedException("A plan's sheet must be one of this sheet's descendants");
        }
        BigDecimal money = amount.setScale(2);
        Plan saved = plans.saveAndFlush(new Plan(sheet, personId, money, start, every, day, end, onto));
        audit.recordOnCommit("PLAN_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " amount=" + money.toPlainString() + " start=" + start + (day != null ? " day=" + day : " every=" + every) + " end=" + end
                + (onto != null ? " sheet=" + onto : ""));
        return saved;
    }

    /** The sheet's descendants (children, their children, ...), each once; never the sheet itself. */
    private Set<String> descendants(String sheet) {
        Set<String> seen = new LinkedHashSet<>(List.of(sheet));
        Deque<String> todo = new ArrayDeque<>(List.of(sheet));
        while (!todo.isEmpty()) {
            for (String child : sheets.children(todo.poll())) {
                if (seen.add(child)) {
                    todo.add(child);
                }
            }
        }
        seen.remove(sheet);
        return seen;
    }

    /**
     * For every plan on the sheet in the order added, makes a DRAFT claim of the plan's amount, dated
     * that day with an empty note, for every plan date up to the plan's end and the sheet's today
     * that has none yet. Each claim is added by the claim form's rules, as its own change: a date the
     * form refuses is skipped (and tried again next time). A plan naming a descendant sheet makes
     * its claims on that sheet, by that sheet's rules and in its audit, for the person there of the
     * same name as the plan's person (none when there is no such person). Answers how many were made.
     */
    public int generate(String sheet, String user) {
        LocalDate today = sheets.today(sheet);
        if (sheets.archived(sheet) || access.isViewer(sheet, user)) {
            return 0; // a viewer makes nothing; nothing is made on an archived sheet
        }
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheet)) {
            String onto = plan.getTargetSheetId() == null ? sheet : plan.getTargetSheetId();
            Long personId = plan.getPersonId();
            if (!onto.equals(sheet)) {
                Optional<Person> there = people.findByIdAndSheetId(plan.getPersonId(), sheet)
                        .flatMap(p -> people.findBySheetIdAndNameKey(onto, Person.keyOf(p.getName())));
                if (there.isEmpty() || sheets.archived(onto)) {
                    continue; // no person of that name there (or the sheet is archived): nothing made
                }
                personId = there.get().getId();
            }
            Long forPerson = personId;
            List<PlanPause> paused = pauses.findByPlanId(plan.getId());
            for (LocalDate on : plan.datesUpTo(today)) {
                if (skips(paused, on) || made.existsByPlanIdAndOn(plan.getId(), on)) {
                    continue;
                }
                try {
                    boolean added = rollup.change(onto, user, () -> {
                        if (made.existsByPlanIdAndOn(plan.getId(), on)) {
                            return false; // made meanwhile by another generate
                        }
                        Claim claim = claims.add(onto, user, forPerson, plan.getAmount(), on, "", null);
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
