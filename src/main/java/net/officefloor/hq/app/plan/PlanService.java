package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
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
 * again next time. A plan date on or after the day a plan was paused and before the day it was
 * resumed is skipped for good: nothing is made for it and it is left out of the plan's next dates.
 * A plan naming one of the sheet's descendants makes its claims on that sheet instead, for the person
 * of the same name there (nothing when there is none), by that sheet's rules and in its audit; the
 * plan's dates and count are still kept on the plan's own sheet.
 */
@Service
public class PlanService {

    /** A plan with how many claims it has made so far. */
    public record PlanWithCount(Plan plan, long generated, List<LocalDate> nextDates, boolean paused,
            List<PlanChange> changes) {
    }

    private final PlanRepository plans;
    private final PlanDateRepository dates;
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final ClaimService claims;
    private final ClaimRepository claimStore;
    private final SheetService sheets;
    private final SheetRepository sheetStore;
    private final RoleService roles;
    private final Audit audit;
    private final TransactionTemplate transactions;

    public PlanService(PlanRepository plans, PlanDateRepository dates, PlanPauseRepository pauses,
            PlanChangeRepository changes, PersonRepository people, ClaimService claims,
            ClaimRepository claimStore,
            SheetService sheets, SheetRepository sheetStore, RoleService roles, Audit audit,
            PlatformTransactionManager transactionManager) {
        this.plans = plans;
        this.dates = dates;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.claims = claims;
        this.claimStore = claimStore;
        this.sheets = sheets;
        this.sheetStore = sheetStore;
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
        Map<Long, List<PlanPause>> paused = pausesBySheet(sheetId);
        Map<Long, List<PlanChange>> changed = new HashMap<>();
        for (PlanChange c : changes.findBySheetIdOrderByIdAsc(sheetId)) {
            changed.computeIfAbsent(c.getPlanId(), k -> new ArrayList<>()).add(c);
        }
        LocalDate today = sheets.today(sheetId);
        return plans.findBySheetIdOrderByIdAsc(sheetId).stream().map(p -> {
            List<PlanPause> mine = paused.getOrDefault(p.getId(), List.of());
            return new PlanWithCount(p, counts.getOrDefault(p.getId(), 0L), nextDates(p, mine, today, 5),
                    mine.stream().anyMatch(PlanPause::isOpen), changed.getOrDefault(p.getId(), List.of()));
        }).toList();
    }

    private Map<Long, List<PlanPause>> pausesBySheet(String sheetId) {
        Map<Long, List<PlanPause>> out = new HashMap<>();
        for (PlanPause pause : pauses.findBySheetId(sheetId)) {
            out.computeIfAbsent(pause.getPlanId(), k -> new ArrayList<>()).add(pause);
        }
        return out;
    }

    private static boolean skipped(List<PlanPause> pauses, LocalDate on) {
        return pauses.stream().anyMatch(p -> p.skips(on));
    }

    /** The first {@code count} plan dates after {@code after}, the ones a pause skips left out. */
    private static List<LocalDate> nextDates(Plan plan, List<PlanPause> pauses, LocalDate after, int count) {
        if (pauses.stream().anyMatch(PlanPause::isOpen)) {
            return List.of();
        }
        List<LocalDate> out = new ArrayList<>();
        LocalDate cursor = after;
        while (out.size() < count) {
            List<LocalDate> batch = plan.datesAfter(cursor, count);
            if (batch.isEmpty()) {
                break;
            }
            for (LocalDate on : batch) {
                if (out.size() < count && !skipped(pauses, on)) {
                    out.add(on);
                }
            }
            cursor = batch.get(batch.size() - 1);
        }
        return out;
    }

    /**
     * Pause (or resume) a plan as of the sheet's today. Pausing a paused plan, or resuming a running
     * one, is refused (409).
     */
    @Transactional
    public void pause(String sheetId, Long planId, boolean on, String by) {
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
        LocalDate today = sheets.today(sheetId);
        var open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId);
        if (on) {
            if (open.isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the plan is already paused");
            }
            pauses.saveAndFlush(new PlanPause(sheetId, planId, today));
        } else {
            PlanPause pause = open
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the plan is not paused"));
            pause.resume(today.isBefore(pause.getPausedOn()) ? pause.getPausedOn() : today);
            pauses.saveAndFlush(pause);
        }
        String name = people.findByIdAndSheetId(plan.getPersonId(), sheetId).map(Person::getName).orElse("");
        audit.change(on ? "PLAN_PAUSED" : "PLAN_RESUMED", sheetId, by, "name", name, "start", plan.getStartDate());
    }

    /**
     * Change a plan's amount as of the sheet's today: the claims generated from then on take it, and
     * the claims it has already generated that are still DRAFT take it too, each edited as the claim
     * form would (its date, note and other fields kept, in plan-date order, writing CLAIM_EDITED);
     * claims in any other status keep theirs. Each draft is edited in its own transaction, so one the
     * claim form refuses (held open by another user, in a closed period, ...) keeps its amount. A
     * negative amount is refused (409).
     */
    public void changeAmount(String sheetId, Long planId, BigDecimal amount, String by) {
        Plan plan = transactions.execute(tx -> {
            Plan p = plans.findById(planId).filter(x -> x.getSheetId().equals(sheetId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
            if (amount.signum() < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's amount cannot be negative");
            }
            p.changeAmount(amount);
            plans.saveAndFlush(p);
            changes.saveAndFlush(new PlanChange(sheetId, planId, sheets.today(sheetId), amount));
            String name = people.findByIdAndSheetId(p.getPersonId(), sheetId).map(Person::getName).orElse("");
            audit.change("PLAN_CHANGED", sheetId, by, "name", name, "start", p.getStartDate(),
                    "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
            return p;
        });
        String claimSheet = plan.getTargetSheetId() != null ? plan.getTargetSheetId() : sheetId;
        for (PlanDate made : dates.findByPlanIdOrderByOnDateAsc(planId)) {
            Claim claim = claimStore.findByIdAndSheetId(made.getClaimId(), claimSheet).orElse(null);
            if (claim == null || claim.getStatus() != ClaimStatus.DRAFT) {
                continue;
            }
            try {
                transactions.executeWithoutResult(tx -> claims.edit(claimSheet, claim.getId(), amount,
                        claim.getDate(), claim.getNote(), claim.getCorrects(), claim.getRef(), claim.getTags(), by));
            } catch (ResponseStatusException refused) {
                // the claim form refuses this edit: the draft keeps its amount
            }
        }
    }

    /**
     * Add a plan to a person. A missing start takes the sheet's today; an end before the start, a
     * negative amount, an interval below 1, a day of the month outside 1 to 31, or not exactly one of
     * interval and day, or a named sheet that is not one of the sheet's descendants is refused (409).
     */
    @Transactional
    public Plan add(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String by) {
        return add(sheetId, personId, amount, start, every, day, end, null, by);
    }

    /** Add a plan, as above, whose claims are made on a descendant sheet (none: its own sheet). */
    @Transactional
    public Plan add(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String target, String by) {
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
        if (target != null && !isDescendant(target, sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's sheet must be one of this sheet's descendants");
        }
        Plan saved = plans.saveAndFlush(new Plan(sheetId, personId, amount, from, every, day, end, target));
        List<Object> fields = new ArrayList<>(List.of("name", person.getName(),
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "start", from, every != null ? "every" : "day", every != null ? every : day, "end", end));
        if (target != null) {
            fields.add("sheet");
            fields.add(target);
        }
        audit.change("PLAN_ADDED", sheetId, by, fields.toArray());
        return saved;
    }

    /** Whether {@code sheetId} lies down {@code ancestorId}'s children: {@code ancestorId} is up its parent chain. */
    private boolean isDescendant(String sheetId, String ancestorId) {
        Set<String> seen = new HashSet<>();
        String up = sheetStore.findById(sheetId).map(Sheet::getParent).orElse(null);
        while (up != null && seen.add(up)) {
            if (up.equals(ancestorId)) {
                return true;
            }
            up = sheetStore.findById(up).map(Sheet::getParent).orElse(null);
        }
        return false;
    }

    /** Make the plans' due claims: how many were made (none for a viewer or an archived sheet). */
    public int generate(String sheetId, String by) {
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return 0;
        }
        LocalDate today = sheets.today(sheetId);
        int made = 0;
        Map<Long, List<PlanPause>> paused = pausesBySheet(sheetId);
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            List<PlanPause> mine = paused.getOrDefault(plan.getId(), List.of());
            String target = sheetId;
            Long personId = plan.getPersonId();
            if (plan.getTargetSheetId() != null) {
                target = plan.getTargetSheetId();
                String name = people.findByIdAndSheetId(plan.getPersonId(), sheetId).map(Person::getName).orElse(null);
                personId = name == null || sheets.isArchived(target) ? null
                        : people.findBySheetIdAndNameIgnoreCase(target, name).map(Person::getId).orElse(null);
                if (personId == null) {
                    continue;
                }
            }
            String claimSheet = target;
            Long claimPerson = personId;
            LocalDate last = plan.getEndDate().isBefore(today) ? plan.getEndDate() : today;
            for (LocalDate on : plan.datesUpTo(last)) {
                if (skipped(mine, on) || dates.existsByPlanIdAndOnDate(plan.getId(), on)) {
                    continue;
                }
                LocalDate day = on;
                try {
                    transactions.executeWithoutResult(tx -> {
                        Claim claim = claims.add(claimSheet, claimPerson, plan.getAmount(), day, "", by);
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
