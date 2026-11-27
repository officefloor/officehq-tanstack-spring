package net.officefloor.hq.app.plan;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * A person's plans, and generating their claims: for every plan on the sheet in the order they were
 * added, a DRAFT claim with the plan's amount and an empty note for each plan date (the start, then
 * every N days) up to the plan's end and the sheet's today that has none yet, dated that day, by the
 * claim form's rules. A date the claim form refuses is skipped, and tried again by the next generate.
 */
@Service
public class PlanService {

    private final PlanRepository plans;
    private final PlanClaimRepository made;
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimService claims;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate each;
    private final SheetParentRepository parents;
    private final AccessService access;
    private final ClaimRepository claimRepository;

    public PlanService(PlanRepository plans, PlanClaimRepository made, PlanPauseRepository pauses,
            PlanChangeRepository changes, PersonRepository people, SheetService sheets,
            ClaimService claims, EntityManager entityManager, ApplicationEventPublisher events,
            PlatformTransactionManager txManager, SheetParentRepository parents, AccessService access,
            ClaimRepository claimRepository) {
        this.claimRepository = claimRepository;
        this.parents = parents;
        this.access = access;
        this.plans = plans;
        this.made = made;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.sheets = sheets;
        this.claims = claims;
        this.entityManager = entityManager;
        this.events = events;
        this.each = new TransactionTemplate(txManager);
        this.each.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The sheet's plans, in the order they were added. */
    @Transactional(readOnly = true)
    public List<Plan> list(String sheetId) {
        sheets.get(sheetId);
        return plans.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The sheet's today, from which a plan's next dates are counted. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.get(sheetId).getToday();
    }

    /** How many claims each of the sheet's plans has made so far, by plan id. */
    @Transactional(readOnly = true)
    public Map<Long, Long> generated(String sheetId) {
        Map<Long, Long> out = new HashMap<>();
        for (Object[] row : made.countsBySheet(sheetId)) {
            out.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return out;
    }

    /**
     * Add a plan to a person, either every N days ({@code every}) or monthly on a day of the month
     * ({@code day}, 1 to 31): exactly one of the two is given. A start left out takes the sheet's today.
     * An end before the start, an interval below 1, a day outside 1 to 31, or an amount the claim form would refuse for a claim correcting nothing
     * (negative), is refused. A plan may name one of the sheet's descendants ({@code target}, null: none),
     * on which its claims are then made; a sheet that is not a descendant is refused.
     */
    @Transactional
    public Plan add(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String target, String user) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate from = start != null ? start : sheets.get(sheetId).getToday();
        if (amount.signum() < 0) {
            throw refused("A plan's amount cannot be negative");
        }
        if ((every == null) == (day == null)) {
            throw refused("A plan repeats either every N days or on a day of the month");
        }
        if (every != null && every < 1) {
            throw refused("A plan repeats every 1 day or more");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw refused("A plan's day of the month is 1 to 31");
        }
        if (end == null || end.isBefore(from)) {
            throw refused("A plan's end cannot be before its start");
        }
        if (target != null && !parents.descendants(sheetId).contains(target)) {
            throw refused("A plan's sheet must be one of the sheet's descendants");
        }
        Plan saved = plans.saveAndFlush(
                new Plan(sheetId, personId, amount.setScale(2), from, every, day, end, target));
        List<String> fields = new java.util.ArrayList<>(List.of("name=" + person.getName(),
                "amount=" + saved.getAmount().setScale(2).toPlainString(), "start=" + saved.getStart(),
                saved.getDay() != null ? "day=" + saved.getDay() : "every=" + saved.getEvery(),
                "end=" + saved.getEnd()));
        if (target != null) {
            fields.add("sheet=" + target);
        }
        events.publishEvent(new AuditEvent("PLAN_ADDED", sheetId, user.strip(), fields.toArray(String[]::new)));
        return saved;
    }

    /** Each of the sheet's plans' pauses, by plan id (a plan never paused has none). */
    @Transactional(readOnly = true)
    public Map<Long, List<PlanPause>> pauses(String sheetId) {
        List<Long> ids = plans.findBySheetIdOrderByIdAsc(sheetId).stream().map(Plan::getId).toList();
        Map<Long, List<PlanPause>> out = new HashMap<>();
        for (PlanPause p : pauses.findByPlanIdIn(ids)) {
            out.computeIfAbsent(p.getPlanId(), k -> new java.util.ArrayList<>()).add(p);
        }
        return out;
    }

    /**
     * Pause a plan as of the sheet's today: its dates from today until it is resumed are skipped. Pausing
     * a paused plan is refused.
     */
    @Transactional
    public Plan pause(String sheetId, Long planId, String user) {
        Plan plan = locked(sheetId, planId);
        if (pauses.findFirstByPlanIdAndResumedOnIsNull(planId).isPresent()) {
            throw refused("The plan is already paused");
        }
        pauses.saveAndFlush(new PlanPause(planId, sheets.get(sheetId).getToday()));
        audit("PLAN_PAUSED", plan, user);
        return plan;
    }

    /** Resume a paused plan as of the sheet's today. Resuming a running plan is refused. */
    @Transactional
    public Plan resume(String sheetId, Long planId, String user) {
        Plan plan = locked(sheetId, planId);
        PlanPause open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId)
                .orElseThrow(() -> refused("The plan is not paused"));
        LocalDate today = sheets.get(sheetId).getToday();
        open.resume(today.isBefore(open.getPausedOn()) ? open.getPausedOn() : today);
        pauses.saveAndFlush(open);
        audit("PLAN_RESUMED", plan, user);
        return plan;
    }

    /** Each of the sheet's plans' amount changes, oldest first, by plan id (a plan never changed has none). */
    @Transactional(readOnly = true)
    public Map<Long, List<PlanChange>> changes(String sheetId) {
        List<Long> ids = plans.findBySheetIdOrderByIdAsc(sheetId).stream().map(Plan::getId).toList();
        Map<Long, List<PlanChange>> out = new HashMap<>();
        for (PlanChange c : changes.findByPlanIdInOrderByIdAsc(ids)) {
            out.computeIfAbsent(c.getPlanId(), k -> new java.util.ArrayList<>()).add(c);
        }
        return out;
    }

    /**
     * Change a plan's amount as of the sheet's today: the claims generated from then on take the new
     * amount, and those it already made that are still DRAFT are changed to it, each as the claim form
     * would edit it (its own transaction and audit lines, after the plan's change; one the claim form
     * refuses keeps its amount). Claims in any other status keep theirs. A negative amount is refused.
     */
    public Plan changeAmount(String sheetId, Long planId, BigDecimal amount, String user) {
        Plan plan = each.execute(status -> changePlanAmount(sheetId, planId, amount, user));
        BigDecimal value = plan.getAmount().setScale(2);
        String claimSheet = plan.getTargetSheet() != null ? plan.getTargetSheet() : sheetId;
        for (PlanClaim pc : made.findByPlanIdOrderByPlanDateAscIdAsc(planId)) {
            try {
                each.executeWithoutResult(status -> editDraft(claimSheet, pc.getClaimId(), value, user));
            } catch (ResponseStatusException e) {
                // refused by the claim form: that draft keeps its amount
            }
        }
        return plan;
    }

    private Plan changePlanAmount(String sheetId, Long planId, BigDecimal amount, String user) {
        Plan plan = locked(sheetId, planId);
        if (amount.signum() < 0) {
            throw refused("A plan's amount cannot be negative");
        }
        BigDecimal value = amount.setScale(2);
        plan.changeAmount(value);
        plans.saveAndFlush(plan);
        changes.saveAndFlush(new PlanChange(planId, sheets.get(sheetId).getToday(), value));
        String name = people.findById(plan.getPersonId()).map(Person::getName).orElse("");
        events.publishEvent(new AuditEvent("PLAN_CHANGED", sheetId, user.strip(), "name=" + name,
                "start=" + plan.getStart(), "amount=" + value.toPlainString()));
        return plan;
    }

    /** Edit one of the plan's claims to the amount, keeping the rest, when it is a DRAFT of another amount. */
    private void editDraft(String claimSheet, Long claimId, BigDecimal value, String user) {
        Claim claim = claimRepository.findByIdAndSheetId(claimId, claimSheet).orElse(null);
        if (claim == null || claim.getStatus() != ClaimStatus.DRAFT
                || claim.getAmount().compareTo(value) == 0) {
            return;
        }
        claims.update(claimSheet, claimId, value, claim.getDate(), claim.getNote(), claim.getCorrects(),
                claim.getRef(), claim.getTags(), user);
    }

    private Plan locked(String sheetId, Long planId) {
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such plan"));
        entityManager.lock(plan, LockModeType.PESSIMISTIC_WRITE);
        return plan;
    }

    private void audit(String event, Plan plan, String user) {
        String name = people.findById(plan.getPersonId()).map(Person::getName).orElse("");
        events.publishEvent(new AuditEvent(event, plan.getSheetId(), user.strip(), "name=" + name,
                "start=" + plan.getStart()));
    }

    /**
     * Generate every plan's due claims, each claim in its own transaction (with its own audit lines),
     * so a date the claim form refuses is skipped without undoing the others. Returns how many were made.
     */
    public int generate(String sheetId, String user) {
        Sheet sheet = sheets.get(sheetId);
        LocalDate today = sheet.getToday();
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            for (LocalDate day : plan.datesUpTo(today, pauses.findByPlanIdOrderByIdAsc(plan.getId()))) {
                if (made.existsByPlanIdAndPlanDate(plan.getId(), day)) {
                    continue;
                }
                Boolean done;
                try {
                    done = each.execute(status -> makeOne(sheetId, plan.getId(), day, user));
                } catch (ResponseStatusException e) {
                    done = false; // refused by the claim form: tried again next time
                }
                if (Boolean.TRUE.equals(done)) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Whether any plan has a date up to the sheet's today, not skipped by a pause, with no claim made for it yet. */
    @Transactional(readOnly = true)
    public boolean hasDue(String sheetId) {
        LocalDate today = sheets.get(sheetId).getToday();
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            for (LocalDate day : plan.datesUpTo(today, pauses.findByPlanIdOrderByIdAsc(plan.getId()))) {
                if (!made.existsByPlanIdAndPlanDate(plan.getId(), day)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Make the plan's claim for the day, unless (under the plan's lock) it has one already. */
    private boolean makeOne(String sheetId, Long planId, LocalDate day, String user) {
        Plan plan = plans.findById(planId).orElse(null);
        if (plan == null || !plan.getSheetId().equals(sheetId)) {
            return false;
        }
        entityManager.lock(plan, LockModeType.PESSIMISTIC_WRITE);
        if (made.existsByPlanIdAndPlanDate(planId, day)
                || pauses.findByPlanIdOrderByIdAsc(planId).stream().anyMatch(p -> p.covers(day))) {
            return false;
        }
        String target = plan.getTargetSheet();
        Claim claim;
        if (target == null) {
            claim = claims.add(sheetId, plan.getPersonId(), plan.getAmount().setScale(2), day, "", user);
        } else {
            // Made on the descendant, for its person of the same name (none: nothing made, tried again
            // next time), by that sheet's rules and in its audit.
            if (access.isArchived(target) || access.isViewer(target, user)) {
                return false;
            }
            Long personId = namesake(sheetId, plan.getPersonId(), target);
            if (personId == null) {
                return false;
            }
            claim = claims.add(target, personId, plan.getAmount().setScale(2), day, "", user);
        }
        made.saveAndFlush(new PlanClaim(sheetId, planId, day, claim.getId()));
        return true;
    }

    /** The id of the person on {@code target} with the same name as the plan's person, or null when none. */
    private Long namesake(String sheetId, Long personId, String target) {
        String name = people.findByIdAndSheetId(personId, sheetId).map(Person::getName).orElse(null);
        if (name == null) {
            return null;
        }
        List<Person> found = people.findBySheetIdAndNameIgnoreCase(target, name);
        return found.stream().filter(p -> p.getName().equals(name)).findFirst()
                .or(() -> found.stream().findFirst()).map(Person::getId).orElse(null);
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
