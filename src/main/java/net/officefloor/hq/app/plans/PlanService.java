package net.officefloor.hq.app.plans;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimStatus;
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
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final SettingService settings;
    private final TransactionTemplate eachClaim;
    private final ClaimRepository claimRepo;

    public PlanService(PlanRepository plans, PlanClaimRepository made, PlanPauseRepository pauses, PlanChangeRepository changes, PersonRepository people, ClaimService claims,
                       SheetService sheets, ApplicationEventPublisher events, PlatformTransactionManager tx,
                       SettingService settings, ClaimRepository claimRepo) {
        this.claimRepo = claimRepo;
        this.settings = settings;
        this.plans = plans;
        this.made = made;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.events = events;
        this.eachClaim = new TransactionTemplate(tx);
        this.eachClaim.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** A plan as listed: the plan, how many claims it has made so far, and its next dates after the sheet's today. */
    public record Listed(Plan plan, int generated, List<LocalDate> nextDates, boolean paused, List<PlanChange> changes) {}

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
        Map<Long, List<PlanPause>> paused = new HashMap<>();
        for (PlanPause pp : pauses.findByPlanIdIn(all.stream().map(Plan::getId).toList())) {
            paused.computeIfAbsent(pp.getPlanId(), k -> new java.util.ArrayList<>()).add(pp);
        }
        Map<Long, List<PlanChange>> changed = new HashMap<>();
        for (PlanChange pc : changes.findByPlanIdInOrderByIdAsc(all.stream().map(Plan::getId).toList())) {
            changed.computeIfAbsent(pc.getPlanId(), k -> new java.util.ArrayList<>()).add(pc);
        }
        LocalDate today = sheets.today(sheetId);
        return all.stream().map(p -> {
            List<PlanPause> its = paused.getOrDefault(p.getId(), List.of());
            return new Listed(p, counts.getOrDefault(p.getId(), 0), nextDates(p, its, today),
                    its.stream().anyMatch(PlanPause::isOpen), changed.getOrDefault(p.getId(), List.of()));
        }).toList();
    }

    /** A plan's next dates: the first few plan dates after the sheet's today and on or before its end, those its
     *  pauses skip left out (none while it is paused and not resumed). */
    @Transactional(readOnly = true)
    public List<LocalDate> nextDates(String sheetId, Plan plan) {
        return nextDates(plan, pauses.findByPlanId(plan.getId()), sheets.today(sheetId));
    }

    private static List<LocalDate> nextDates(Plan plan, List<PlanPause> its, LocalDate today) {
        LocalDate stopFrom = its.stream().filter(PlanPause::isOpen).map(PlanPause::getPausedOn).findFirst().orElse(null);
        return plan.datesAfter(today, NEXT_DATES, d -> skipped(its, d), stopFrom);
    }

    private static boolean skipped(List<PlanPause> its, LocalDate d) {
        return its.stream().anyMatch(pp -> pp.skips(d));
    }

    /** Pause a plan from the sheet's today: refused (409, nothing written) when it is already paused; 404 when the
     *  plan is not on the sheet. */
    @Transactional
    public void pause(String sheetId, String user, long planId) {
        sheets.load(sheetId, user);
        Plan plan = find(sheetId, planId);
        if (pauses.findFirstByPlanIdAndResumedOnIsNull(planId).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the plan is already paused");
        pauses.saveAndFlush(new PlanPause(planId, sheets.today(sheetId)));
        events.publishEvent(PlanChanged.paused(user, personName(sheetId, plan), plan));
    }

    /** Resume a paused plan from the sheet's today: refused (409, nothing written) when it is not paused; 404 when the
     *  plan is not on the sheet. */
    @Transactional
    public void resume(String sheetId, String user, long planId) {
        sheets.load(sheetId, user);
        Plan plan = find(sheetId, planId);
        PlanPause open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the plan is not paused"));
        open.resume(sheets.today(sheetId));
        pauses.saveAndFlush(open);
        events.publishEvent(PlanChanged.resumed(user, personName(sheetId, plan), plan));
    }

    /** Change a plan's amount from the sheet's today: the claims generated from then on take the new amount, those
     *  already generated that are still DRAFT take it too — each edited as the claim form would edit it, in its own
     *  transaction after the plan's change (one the form refuses keeps its amount) — and those in any other status
     *  keep theirs. The change is kept in the plan's list of changes. 404 when the plan is not on the sheet. */
    public void changeAmount(String sheetId, String user, long planId, BigDecimal amount) {
        Plan plan = eachClaim.execute(status -> {
            sheets.load(sheetId, user);
            Plan p = find(sheetId, planId);
            p.changeAmount(amount);
            plans.saveAndFlush(p);
            changes.saveAndFlush(new PlanChange(planId, sheets.today(sheetId), amount));
            events.publishEvent(PlanChanged.amountChanged(user, personName(sheetId, p), p));
            return p;
        });
        String claimSheet = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
        List<PlanClaim> its = new java.util.ArrayList<>(made.findByPlanId(planId));
        its.sort(java.util.Comparator.comparing(PlanClaim::getOnDate).thenComparing(PlanClaim::getId));
        for (PlanClaim pc : its) editDraft(claimSheet, user, pc.getClaimId(), amount);
    }

    /** Give one generated claim, while it is still DRAFT, the plan's new amount as the claim form would: its date,
     *  note, reference and tags kept. A claim the form refuses is left as it is (nothing written). */
    private void editDraft(String sheetId, String user, long claimId, BigDecimal amount) {
        try {
            eachClaim.executeWithoutResult(status -> {
                Claim claim = claimRepo.findByIdAndSheetId(claimId, sheetId).orElse(null);
                if (claim == null || claim.getStatus() != ClaimStatus.DRAFT) return;
                if (claim.getAmount().compareTo(amount) == 0) return;
                claims.update(sheetId, user, claimId, amount, claim.getDate().toString(), claim.getNote(),
                        claim.getCorrects(), null, null);
            });
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            // refused by the claim form's rules: the claim keeps its amount
        }
    }

    private Plan find(String sheetId, long planId) {
        return plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
    }

    private String personName(String sheetId, Plan plan) {
        return people.findByIdAndSheetId(plan.getPersonId(), sheetId).map(Person::getName).orElse("");
    }

    /** Add a plan to a person on the sheet, either every N days or monthly on a day of the month; a blank start takes
     *  the sheet's today. Refused (400, nothing written) when both or neither of the interval and the day are given,
     *  the interval is below 1, the day is not 1 to 31, or the end is before the start; 404 when the person is not on
     *  the sheet. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, Integer every,
                    Integer day, LocalDate end) {
        return add(sheetId, user, personId, amount, start, every, day, end, null);
    }

    /** {@link #add}, naming one of the sheet's descendants (null: none) whose person of the same name the plan's
     *  claims are generated for; refused (400, nothing written) when the sheet named is not a descendant. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, Integer every,
                    Integer day, LocalDate end, String targetSheet) {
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
        if (targetSheet != null && !settings.descendants(sheetId).contains(targetSheet))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the sheet is not a descendant of this sheet");
        Plan saved = plans.saveAndFlush(new Plan(sheetId, personId, amount, from, every, day, end, targetSheet));
        events.publishEvent(PlanChanged.added(user, person.getName(), saved));
        return saved;
    }

    /** For every plan on the sheet, in the order they were added, a DRAFT claim of the plan's amount, dated that day
     *  with an empty note, for every plan date up to its end and the sheet's today that has none yet and that no pause of the plan skips. Each claim is
     *  added by the claim form's rules in its own transaction: a date the form refuses is skipped (nothing written)
     *  and tried again next time. How many were made. */
    public int generate(String sheetId, String user) {
        // a viewer's press goes through with nothing made
        if (!settings.roleOf(sheetId, user).mayChange()) return 0;
        LocalDate today = sheets.today(sheetId);
        int count = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            Target target = targetOf(sheetId, plan);
            if (target == null) continue;   // no person of the same name on the sheet the plan names
            List<PlanPause> its = pauses.findByPlanId(plan.getId());
            for (LocalDate on : plan.datesUpTo(today)) {
                if (skipped(its, on)) continue;
                if (made.existsByPlanIdAndOnDate(plan.getId(), on)) continue;
                if (makeOne(target, user, plan, on)) count++;
            }
        }
        return count;
    }

    /** Where a plan's claims are made: a sheet and the person on it. */
    private record Target(String sheetId, long personId) {}

    /** The plan's own sheet and person; or, for a plan naming a descendant, that sheet and its person of the plan
     *  person's name (null when there is none). */
    private Target targetOf(String sheetId, Plan plan) {
        if (plan.getTargetSheetId() == null) return new Target(sheetId, plan.getPersonId());
        String name = personName(sheetId, plan);
        return people.findByName(plan.getTargetSheetId(), name)
                .map(p -> new Target(plan.getTargetSheetId(), p.getId())).orElse(null);
    }

    private boolean makeOne(Target target, String user, Plan plan, LocalDate on) {
        try {
            return Boolean.TRUE.equals(eachClaim.execute(status -> {
                if (made.existsByPlanIdAndOnDate(plan.getId(), on)) return false;
                Claim claim = claims.add(target.sheetId(), user, target.personId(), plan.getAmount(), on.toString(), "", null, null);
                made.saveAndFlush(new PlanClaim(plan.getId(), on, claim.getId()));
                return true;
            }));
        } catch (ResponseStatusException | DataIntegrityViolationException e) {
            return false;   // refused by the claim form's rules, or made meanwhile by another press: skipped
        }
    }
}
