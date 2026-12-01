package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PlanService {

    /** The claim form's amount without a correction: 0.00 or more, up to two decimals. */
    private static final Pattern AMOUNT = Pattern.compile("\\s*\\d{1,15}(\\.\\d{1,2})?\\s*");
    private static final Pattern EVERY = Pattern.compile("\\s*\\d{1,9}\\s*");

    /** How many of a plan's next dates are shown. */
    public static final int NEXT_DATES = 5;

    /** A plan with how many claims it has made so far and its next dates after the sheet's today. */
    public record PlanCount(Plan plan, int generated, List<LocalDate> nextDates, boolean paused,
            List<PlanChange> changes) {
    }

    private final PlanRepository plans;
    private final PlanClaimRepository made;
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;
    private final TransactionTemplate eachDate;

    public PlanService(PlanRepository plans, PlanClaimRepository made, PlanPauseRepository pauses,
            PlanChangeRepository changes, PersonRepository people, ClaimService claims,
            SheetService sheets, ViewerGuard viewers, Audit audit, PlatformTransactionManager transactions) {
        this.plans = plans;
        this.made = made;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
        this.eachDate = new TransactionTemplate(transactions);
        this.eachDate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The sheet's plans, in the order they were added, each with how many claims it has made. */
    @Transactional(readOnly = true)
    public List<PlanCount> list(String sheetId) {
        LocalDate today = sheets.today(sheetId); // refuses a sheet never loaded
        Map<Long, Integer> counts = new HashMap<>();
        for (PlanClaim c : made.findBySheetId(sheetId)) {
            counts.merge(c.getPlanId(), 1, Integer::sum);
        }
        Map<Long, List<PlanPause>> paused = pausesOf(sheetId);
        Map<Long, List<PlanChange>> changed = new HashMap<>();
        for (PlanChange c : changes.findBySheetIdOrderByIdAsc(sheetId)) {
            changed.computeIfAbsent(c.getPlanId(), k -> new ArrayList<>()).add(c);
        }
        return plans.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> {
                    List<PlanPause> mine = paused.getOrDefault(p.getId(), List.of());
                    return new PlanCount(p, counts.getOrDefault(p.getId(), 0),
                            p.nextDates(today, NEXT_DATES, d -> skipped(mine, d)),
                            mine.stream().anyMatch(PlanPause::isOpen),
                            changed.getOrDefault(p.getId(), List.of()));
                })
                .toList();
    }

    /** The sheet's plan pauses, by plan. */
    private Map<Long, List<PlanPause>> pausesOf(String sheetId) {
        Map<Long, List<PlanPause>> byPlan = new HashMap<>();
        for (PlanPause pause : pauses.findBySheetId(sheetId)) {
            byPlan.computeIfAbsent(pause.getPlanId(), k -> new ArrayList<>()).add(pause);
        }
        return byPlan;
    }

    private static boolean skipped(List<PlanPause> pauses, LocalDate date) {
        return pauses.stream().anyMatch(p -> p.skips(date));
    }

    /** Pause (true) or resume (false) the plan on the sheet's today. Refused for a plan already paused,
     *  or one not paused. */
    @Transactional
    public PlanCount pause(String sheetId, String user, Long planId, boolean on) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new InvalidPlanException("No such plan: " + planId));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, plan.getPersonId()));
        List<PlanPause> mine = pauses.findByPlanId(planId);
        PlanPause open = mine.stream().filter(PlanPause::isOpen).findFirst().orElse(null);
        if (on) {
            if (open != null) {
                throw new PlanPauseRefusedException("The plan is already paused");
            }
            pauses.saveAndFlush(new PlanPause(sheetId, planId, today));
        } else {
            if (open == null) {
                throw new PlanPauseRefusedException("The plan is not paused");
            }
            open.resume(today);
            pauses.saveAndFlush(open);
        }
        audit.change(on ? "PLAN_PAUSED" : "PLAN_RESUMED", sheetId, user, "name=" + person.getName(),
                "start=" + plan.getStart());
        List<PlanPause> now = pauses.findByPlanId(planId);
        int generated = (int) made.findByPlanIdIn(List.of(planId)).size();
        return new PlanCount(plan, generated, plan.nextDates(today, NEXT_DATES, d -> skipped(now, d)), on,
                changes.findByPlanIdOrderByIdAsc(planId));
    }

    /** Change the plan's amount on the sheet's today: the claims generated from then on take it, and so
     *  do the claims it already generated that are still DRAFT, each edited as the claim form edits it
     *  (its date, note, corrected claim, reference and tags kept; writing CLAIM_EDITED). A draft the form
     *  refuses to edit (locked by another user, in a closed period, with lines, ...) keeps its amount;
     *  claims in any other status keep theirs. Refused for a bad amount. The plan's change is committed
     *  first, then each draft is edited on its own, so a refused one rolls back alone. */
    public PlanCount changeAmount(String sheetId, String user, Long planId, String amount) {
        Plan changed = eachDate.execute(status -> {
            viewers.requireEditor(sheetId, user);
            LocalDate today = sheets.today(sheetId);
            Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                    .orElseThrow(() -> new InvalidPlanException("No such plan: " + planId));
            Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                    .orElseThrow(() -> new PersonNotFoundException(sheetId, plan.getPersonId()));
            if (amount == null || !AMOUNT.matcher(amount).matches()) {
                throw new InvalidPlanException("Not an amount of 0.00 or more with up to two decimals: " + amount);
            }
            BigDecimal a = new BigDecimal(amount.trim()).setScale(2);
            plan.changeAmount(a);
            plans.saveAndFlush(plan);
            changes.saveAndFlush(new PlanChange(sheetId, planId, today, a));
            audit.change("PLAN_CHANGED", sheetId, user, "name=" + person.getName(), "start=" + plan.getStart(),
                    "amount=" + a.toPlainString());
            return plan;
        });
        String target = changed.getTargetSheetId() == null ? sheetId : changed.getTargetSheetId();
        List<PlanClaim> generated = made.findByPlanIdIn(List.of(planId)).stream()
                .sorted(Comparator.comparing(PlanClaim::getId)).toList();
        for (PlanClaim c : generated) {
            try {
                eachDate.executeWithoutResult(status -> {
                    Claim claim = claims.find(target, c.getClaimId()).orElse(null);
                    if (claim == null || claim.getStatus() != ClaimStatus.DRAFT) {
                        return; // not a draft any more: it keeps its amount
                    }
                    claims.update(target, user, claim.getId(), changed.getAmount(), claim.getDate(),
                            claim.getNote() == null ? "" : claim.getNote(),
                            claim.getCorrects() == null || claim.getCorrects().isBlank() ? null : claim.getCorrects(), null);
                });
            } catch (RuntimeException refused) {
                // the claim form refuses this edit: the draft keeps its amount
            }
        }
        LocalDate today = sheets.today(sheetId);
        List<PlanPause> mine = pauses.findByPlanId(planId);
        return new PlanCount(changed, generated.size(),
                changed.nextDates(today, NEXT_DATES, d -> skipped(mine, d)),
                mine.stream().anyMatch(PlanPause::isOpen), changes.findByPlanIdOrderByIdAsc(planId));
    }

    /** Add a plan for the person; a blank start is the sheet's today. It runs every N days, or instead
     *  monthly on a day of the month: exactly one is given. Refused for a bad amount, interval (a whole
     *  number of days, 1 or more) or day (1 to 31), a bad date, or an end before the start. */
    /** The plan's next dates after the sheet's today. */
    @Transactional(readOnly = true)
    public List<LocalDate> nextDates(String sheetId, Plan plan) {
        return plan.nextDates(sheets.today(sheetId), NEXT_DATES);
    }

    @Transactional
    public Plan add(String sheetId, String user, Long personId, String amount, String start, String every,
            String day, String end, String sheet) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (amount == null || !AMOUNT.matcher(amount).matches()) {
            throw new InvalidPlanException("Not an amount of 0.00 or more with up to two decimals: " + amount);
        }
        boolean monthly = day != null && !day.isBlank();
        if (monthly) {
            if (every != null && !every.isBlank()) {
                throw new InvalidPlanException("A plan runs every N days or monthly on a day, not both");
            }
            if (!EVERY.matcher(day).matches() || Integer.parseInt(day.trim()) < 1
                    || Integer.parseInt(day.trim()) > 31) {
                throw new InvalidPlanException("Not a day of the month, 1 to 31: " + day);
            }
        } else if (every == null || !EVERY.matcher(every).matches() || Integer.parseInt(every.trim()) < 1) {
            throw new InvalidPlanException("Not a whole number of days, 1 or more: " + every);
        }
        LocalDate from = start == null || start.isBlank() ? today : date(start);
        if (end == null || end.isBlank()) {
            throw new InvalidPlanException("A plan needs an end date");
        }
        LocalDate to = date(end);
        if (to.isBefore(from)) {
            throw new InvalidPlanException("A plan's end is not before its start");
        }
        String target = sheet == null || sheet.isBlank() ? null : sheet.trim();
        if (target != null && !sheets.isDescendant(target, sheetId)) {
            throw new InvalidPlanException("Not a descendant of this sheet: " + target);
        }
        BigDecimal a = new BigDecimal(amount.trim()).setScale(2);
        Integer n = monthly ? null : Integer.valueOf(every.trim());
        Integer d = monthly ? Integer.valueOf(day.trim()) : null;
        Plan plan = plans.saveAndFlush(new Plan(sheetId, personId, a, from, n, d, to, target));
        List<String> fields = new ArrayList<>(List.of("name=" + person.getName(), "amount=" + a.toPlainString(),
                "start=" + from, monthly ? "day=" + d : "every=" + n, "end=" + to));
        if (target != null) {
            fields.add("sheet=" + target);
        }
        audit.change("PLAN_ADDED", sheetId, user, fields.toArray(String[]::new));
        return plan;
    }

    /** Make, for every plan in the order they were added, a DRAFT claim for each plan date up to its end
     *  and the sheet's today that has none yet, by the claim form's rules: a date the form refuses is
     *  skipped (and tried again next time). How many were made. Each claim is made on its own, so a
     *  refused one rolls back alone. */
    public int generate(String sheetId, String user) {
        LocalDate today = sheets.today(sheetId);
        Set<String> done = new HashSet<>();
        for (PlanClaim c : made.findBySheetId(sheetId)) {
            done.add(c.getPlanId() + "@" + c.getOnDate());
        }
        Map<Long, List<PlanPause>> paused = pausesOf(sheetId);
        List<Map.Entry<Plan, LocalDate>> due = new ArrayList<>();
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            List<PlanPause> mine = paused.getOrDefault(plan.getId(), List.of());
            for (LocalDate on : plan.datesUpTo(today)) {
                if (!done.contains(plan.getId() + "@" + on) && !skipped(mine, on)) {
                    due.add(Map.entry(plan, on));
                }
            }
        }
        if (due.isEmpty()) {
            return 0; // nothing to make: nothing changes, whoever pressed
        }
        // each claim is made by the claim form's rules (a viewer, or an archived sheet, is refused there):
        // a date it refuses is skipped, so such a press makes nothing
        int count = 0;
        Map<Long, Long> targetPerson = new HashMap<>();
        for (Map.Entry<Plan, LocalDate> next : due) {
            Plan plan = next.getKey();
            LocalDate on = next.getValue();
            String target = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
            Long personId = plan.getPersonId();
            if (plan.getTargetSheetId() != null) {
                // the person of the same name on the descendant sheet: none there, no claim
                personId = targetPerson.computeIfAbsent(plan.getId(), k -> people.findById(plan.getPersonId())
                        .flatMap(p -> people.findBySheetIdAndNameKey(target, Person.keyOf(p.getName())))
                        .map(Person::getId).orElse(-1L));
                if (personId < 0) {
                    continue;
                }
            }
            Long forPerson = personId;
            try {
                eachDate.executeWithoutResult(status -> {
                    Claim claim = claims.add(target, user, forPerson, plan.getAmount(), on, "",
                            null, null);
                    made.saveAndFlush(new PlanClaim(sheetId, plan.getId(), on, claim.getId()));
                });
                count++;
            } catch (RuntimeException refused) {
                // the claim form refuses this date for now: skipped, tried again next time
            }
        }
        return count;
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new InvalidPlanException("Not a date: " + text);
        }
    }
}
