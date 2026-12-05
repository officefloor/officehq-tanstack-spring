package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * A sheet's plans, and generating their claims: for every plan in the order they were added, a
 * DRAFT claim of the plan's amount for each plan date (the start, then every N days; or a monthly plan's day in each month) up to the end
 * and the sheet's today that has none yet, dated that day with an empty note. Each claim is held to
 * every rule of the claim form in a change of its own: a date the form refuses is skipped, and
 * tried again next time.
 */
@Service
public class PlanService {

    /** How many next plan dates a plan shows. */
    static final int NEXT_DATES = 5;

    /** A plan with how many claims it has made so far, and its next dates after the sheet's today. */
    public record PlanWithCount(Plan plan, long generated, List<LocalDate> nextDates, boolean paused,
            List<PlanChange> changes) {
    }

    /** A plan's dates a pause skips: on or after the day paused and before the day resumed. */
    static Predicate<LocalDate> skippedBy(List<PlanPause> pauses) {
        return d -> pauses.stream().anyMatch(p -> p.skips(d));
    }

    /** A plan with its count, its next dates (none while it is paused) and whether it is paused. */
    private static PlanWithCount withCount(Plan plan, long generated, List<PlanPause> pauses, LocalDate today,
            List<PlanChange> changes) {
        boolean paused = pauses.stream().anyMatch(PlanPause::isOpen);
        List<LocalDate> next = paused ? List.of() : plan.nextDates(today, NEXT_DATES, skippedBy(pauses));
        return new PlanWithCount(plan, generated, next, paused, changes);
    }

    private final PlanRepository plans;
    private final PlanClaimRepository planClaims;
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final ClaimService claims;
    private final TransactionTemplate transactions;
    private final Audit audit;
    private final SettingsService settings;

    public PlanService(PlanRepository plans, PlanClaimRepository planClaims, PersonRepository people,
            SheetService sheets, SheetRepository sheetRows, ClaimService claims, TransactionTemplate transactions,
            Audit audit, SettingsService settings, PlanPauseRepository pauses, PlanChangeRepository changes) {
        this.pauses = pauses;
        this.changes = changes;
        this.settings = settings;
        this.plans = plans;
        this.planClaims = planClaims;
        this.people = people;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.claims = claims;
        this.transactions = transactions;
        this.audit = audit;
    }

    /** The sheet's plans in the order they were added, each with how many claims it has made. */
    @Transactional
    public List<PlanWithCount> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : planClaims.countsBySheet(sheetId)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        LocalDate today = sheets.today(sheetId, user);
        Map<Long, List<PlanPause>> paused = pauses.findBySheet(sheetId).stream()
                .collect(Collectors.groupingBy(PlanPause::getPlanId));
        Map<Long, List<PlanChange>> changed = changes.findBySheet(sheetId).stream()
                .collect(Collectors.groupingBy(PlanChange::getPlanId));
        return plans.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> withCount(p, counts.getOrDefault(p.getId(), 0L), paused.getOrDefault(p.getId(), List.of()),
                        today, changed.getOrDefault(p.getId(), List.of())))
                .toList();
    }

    /**
     * Add a plan for a person; a missing start takes the sheet's today. Refused (422) for an amount
     * that is negative or has more than two decimals, an interval that is not at least 1, a day of the
     * month not from 1 to 31, neither or both of an interval and a day, or an end before the start.
     */
    @Transactional
    public PlanWithCount add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end, String targetSheet) {
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A plan's amount has up to two decimals and is not negative.");
        }
        if ((every == null) == (day == null)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A plan repeats either every N days or monthly on a day of the month.");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A monthly plan's day of the month is from 1 to 31.");
        }
        if (every != null && every < 1) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A plan repeats every whole number of days, at least 1.");
        }
        if (end == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A plan needs an end date.");
        }
        LocalDate from = start == null ? sheets.today(sheetId, user) : start;
        if (end.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A plan cannot end before it starts.");
        }
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String target = targetSheet == null || targetSheet.isBlank() ? null : targetSheet.trim();
        if (target != null && !sheets.descendants(sheetId).contains(target)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A plan's sheet is one of this sheet's descendants: " + target);
        }
        BigDecimal money = amount.setScale(2, RoundingMode.UNNECESSARY);
        Plan saved = plans.saveAndFlush(new Plan(sheetId, person.getId(), money, from, every, day, end, target));
        List<String> fields = new java.util.ArrayList<>(List.of("name=" + person.getName(),
                "amount=" + saved.getAmount().toPlainString(), "start=" + saved.getStart(),
                saved.getDay() != null ? "day=" + saved.getDay() : "every=" + saved.getEvery(),
                "end=" + saved.getEnd()));
        if (target != null) {
            fields.add("sheet=" + target);
        }
        audit.change("PLAN_ADDED", sheetId, user, fields.toArray(String[]::new));
        return withCount(saved, 0, List.of(), sheets.today(sheetId, user), List.of());
    }

    /** Generate the plans' claims: how many were made (none for a viewer, or on an archived sheet). */
    public int generate(String sheetId, String user) {
        List<Plan> all = transactions.execute(t -> {
            sheets.load(sheetId, user);
            return plans.findBySheetIdOrderByIdAsc(sheetId);
        });
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            return 0;
        }
        LocalDate today = transactions.execute(t -> sheets.today(sheetId, user));
        Map<Long, List<PlanPause>> paused = transactions.execute(t -> pauses.findBySheet(sheetId).stream()
                .collect(Collectors.groupingBy(PlanPause::getPlanId)));
        int made = 0;
        for (Plan plan : all) {
            String onSheet = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
            Long personId = plan.getPersonId();
            if (plan.getTargetSheetId() != null) {
                personId = transactions.execute(t -> people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                        .flatMap(p -> people.findBySheetIdAndNameKey(onSheet, Person.keyOf(p.getName())))
                        .map(Person::getId).orElse(null));
                if (personId == null) {
                    continue;
                }
            }
            Long forPerson = personId;
            Predicate<LocalDate> skipped = skippedBy(paused.getOrDefault(plan.getId(), List.of()));
            for (LocalDate date : plan.datesUpTo(today)) {
                if (skipped.test(date)) {
                    continue;
                }
                if (Boolean.TRUE.equals(transactions.execute(t -> planClaims.existsByPlanIdAndDate(plan.getId(), date)))) {
                    continue;
                }
                try {
                    transactions.executeWithoutResult(t -> {
                        Claim claim = claims.add(onSheet, user, forPerson, plan.getAmount(), date, "",
                                null, null, null);
                        planClaims.saveAndFlush(new PlanClaim(plan.getId(), date, claim.getId()));
                    });
                    made++;
                } catch (ResponseStatusException refused) {
                    // the claim form refuses this date now: skipped, tried again next time
                }
            }
        }
        return made;
    }

    /**
     * Pause a plan as of the sheet's today (true) or resume it (false). Refused (409) to pause a
     * paused plan or to resume a running one.
     */
    @Transactional
    public PlanWithCount pause(String sheetId, String user, long planId, boolean on) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such plan"));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate today = sheets.today(sheetId, user);
        var open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId);
        if (on) {
            if (open.isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The plan is already paused.");
            }
            pauses.saveAndFlush(new PlanPause(planId, today));
        } else {
            PlanPause pause = open.orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.CONFLICT, "The plan is not paused."));
            pause.resume(today);
            pauses.saveAndFlush(pause);
        }
        audit.change(on ? "PLAN_PAUSED" : "PLAN_RESUMED", sheetId, user, "name=" + person.getName(),
                "start=" + plan.getStart());
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : planClaims.countsBySheet(sheetId)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return withCount(plan, counts.getOrDefault(planId, 0L), pauses.findByPlanId(planId), today,
                changes.findByPlanIdOrderByIdAsc(planId));
    }

    /**
     * Change a plan's amount as of the sheet's today: the claims generated from now on take the new
     * amount, as do those already generated that are still DRAFT (others keep theirs); the change is listed on the plan. Refused (422) for
     * an amount that is negative or has more than two decimals.
     */
    @Transactional
    public PlanWithCount changeAmount(String sheetId, String user, long planId, BigDecimal amount) {
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A plan's amount has up to two decimals and is not negative.");
        }
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such plan"));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate today = sheets.today(sheetId, user);
        BigDecimal money = amount.setScale(2, RoundingMode.UNNECESSARY);
        plan.setAmount(money);
        plans.saveAndFlush(plan);
        changes.saveAndFlush(new PlanChange(planId, today, money));
        audit.change("PLAN_CHANGED", sheetId, user, "name=" + person.getName(), "start=" + plan.getStart(),
                "amount=" + money.toPlainString());
        // the claims it generated that are still DRAFT take the new amount, each as the claim form
        // would edit it (a refused edit refuses the whole change); the others keep theirs
        String onSheet = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
        for (PlanClaim made : planClaims.findByPlanIdOrderByIdAsc(planId)) {
            claims.updateDraftAmount(onSheet, user, made.getClaimId(), money);
        }
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : planClaims.countsBySheet(sheetId)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return withCount(plan, counts.getOrDefault(planId, 0L), pauses.findByPlanId(planId), today,
                changes.findByPlanIdOrderByIdAsc(planId));
    }
}
