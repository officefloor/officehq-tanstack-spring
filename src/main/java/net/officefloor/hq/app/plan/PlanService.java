package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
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
    private final PlanPauseRepository pauses;
    private final PlanChangeRepository changes;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimService claimService;
    private final ClaimRepository claims;
    private final Audit audit;
    private final TransactionTemplate each;
    private final net.officefloor.hq.app.role.RoleService roles;

    public PlanService(PlanRepository plans, PlanClaimRepository planClaims, PlanPauseRepository pauses, PlanChangeRepository changes, PersonRepository people,
            SheetService sheets, ClaimService claimService, ClaimRepository claims, Audit audit, PlatformTransactionManager transactions,
            net.officefloor.hq.app.role.RoleService roles) {
        this.roles = roles;
        this.plans = plans;
        this.planClaims = planClaims;
        this.pauses = pauses;
        this.changes = changes;
        this.people = people;
        this.sheets = sheets;
        this.claimService = claimService;
        this.claims = claims;
        this.audit = audit;
        this.each = new TransactionTemplate(transactions);
    }

    /** The sheet's plans in the order they were added, with the sheet's today. */
    public record Listed(List<Plan> plans, LocalDate today) {}

    /** The sheet's plans in the order they were added, with the sheet's today. */
    @Transactional
    public Listed list(String sheetId, String user) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        return new Listed(plans.findBySheetIdOrderByIdAsc(sheetId), today);
    }

    /** The sheet's today. */
    @Transactional
    public LocalDate today(String sheetId, String user) {
        return sheets.today(sheetId, user);
    }

    /** How many upcoming plan dates a plan shows. */
    public static final int NEXT_DATES = 5;

    /** How many claims the plan has made so far. */
    @Transactional(readOnly = true)
    public long generated(long planId) {
        return planClaims.countByPlanId(planId);
    }

    /** The plan's pauses, in the order they were made. */
    @Transactional(readOnly = true)
    public List<PlanPause> pauses(long planId) {
        return pauses.findByPlanIdOrderByIdAsc(planId);
    }

    /** The plan's amount changes, oldest first. */
    @Transactional(readOnly = true)
    public List<PlanChange> changes(long planId) {
        return changes.findByPlanIdOrderByIdAsc(planId);
    }

    /** Changes the plan's amount as of the sheet's today: the claims generated from then on are made
     *  with it. The change is kept in the plan's history. The claims the plan already made that are
     *  still DRAFT then take the new amount too, each as the claim form would edit it (keeping its
     *  date, note, corrects and ref), in its own change: one the form refuses keeps its amount. Claims
     *  in any other status keep theirs. */
    public Plan changeAmount(String sheetId, String user, long planId, BigDecimal amount) {
        Plan plan = each.execute(status -> changePlanAmount(sheetId, user, planId, amount));
        String target = plan.getTargetSheet() != null ? plan.getTargetSheet() : sheetId;
        for (PlanClaim made : planClaims.findByPlanIdOrderByDateAsc(planId)) {
            try {
                each.executeWithoutResult(status -> {
                    sheets.lock(target, user);
                    Claim claim = claims.findByIdAndSheetId(made.getClaimId(), target).orElse(null);
                    if (claim == null || claim.getStatus() != ClaimStatus.DRAFT) {
                        return;
                    }
                    claimService.update(target, user, claim.getId(), plan.getAmount(), claim.getDate(),
                            claim.getNote(), claim.getCorrects(), claim.getRef());
                });
            } catch (ResponseStatusException | DataAccessException refused) {
                // Refused as the claim form would refuse it: the claim keeps its amount.
            }
        }
        return plan;
    }

    private Plan changePlanAmount(String sheetId, String user, long planId, BigDecimal amount) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal scaled = amount.setScale(2);
        plan.changeAmount(scaled);
        plans.saveAndFlush(plan);
        changes.saveAndFlush(new PlanChange(planId, today, scaled));
        audit.recordChange("PLAN_CHANGED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " start=" + plan.getStart() + " amount=" + scaled.toPlainString());
        return plan;
    }

    /** Whether the plan is paused now (paused and not resumed). */
    public static boolean paused(List<PlanPause> ps) {
        return ps.stream().anyMatch(p -> p.getResumedOn() == null);
    }

    /** Whether a plan date falls in one of the pauses: skipped, not postponed. */
    public static boolean skipped(List<PlanPause> ps, LocalDate date) {
        return ps.stream().anyMatch(p -> p.skips(date));
    }

    /** Pauses (on) or resumes (off) the plan as of the sheet's today. Refused (409) when pausing a
     *  paused plan or resuming a running one. */
    @Transactional
    public Plan pause(String sheetId, String user, long planId, boolean on) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        java.util.Optional<PlanPause> open = pauses.findFirstByPlanIdAndResumedOnIsNull(planId);
        if (on) {
            if (open.isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "the plan is already paused");
            }
            pauses.saveAndFlush(new PlanPause(planId, today));
        } else {
            PlanPause pause = open.orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.CONFLICT, "the plan is not paused"));
            pause.resume(today);
            pauses.saveAndFlush(pause);
        }
        audit.recordChange((on ? "PLAN_PAUSED" : "PLAN_RESUMED") + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " start=" + plan.getStart());
        return plan;
    }

    /** Adds a plan for a person on the sheet; a blank start takes the sheet's today. It repeats either
     *  every N days or monthly on a day of the month, exactly one of the two. Refused (409) when the end
     *  is before the start, the interval is under 1 day, the day is not 1 to 31, or neither or both
     *  are given, or when a sheet is named (trimmed; blank is none) that is not one of the sheet's
     *  descendants. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end, String targetSheet) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = start != null ? start : today;
        if ((every == null) == (day == null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a plan repeats either every N days or on a day of the month");
        }
        if (every != null && every < 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan repeats every 1 day or more");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's day of the month is 1 to 31");
        }
        if (end.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's end may not be before its start");
        }
        String target = targetSheet == null || targetSheet.isBlank() ? null : targetSheet.trim();
        if (target != null && sheets.descendants(sheetId).stream().noneMatch(s -> s.getId().equals(target))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a plan's sheet must be a descendant of this sheet");
        }
        Plan plan = new Plan(sheetId, personId, amount.setScale(2), from, every, day, end);
        plan.setTargetSheet(target);
        Plan saved = plans.saveAndFlush(plan);
        audit.recordChange("PLAN_ADDED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " amount=" + saved.getAmount().setScale(2).toPlainString() + " start=" + saved.getStart()
                + (saved.getDay() != null ? " day=" + saved.getDay() : " every=" + saved.getEvery())
                + " end=" + saved.getEnd()
                + (saved.getTargetSheet() != null ? " sheet=" + saved.getTargetSheet() : ""));
        return saved;
    }

    /** How many claims a generate made. */
    public record Result(int made) {}

    /**
     * For every plan on the sheet, in the order they were added, a DRAFT claim of the plan's amount,
     * dated the plan date with an empty note, for each plan date (the start, then every N days; or the
     * day of the month in each month from the start's month, not before the start) up to
     * the plan's end and the sheet's today that has no claim from the plan yet. Each claim is added
     * as the claim form would, in its own change: a date the form refuses is skipped (writing
     * nothing) and tried again next time. A date in one of the plan's pauses is skipped for good.
     * A plan naming a descendant sheet makes its claims there instead, for the person of the same
     * name on that sheet (none while there is no such person), by that sheet's rules and audit.
     */
    public Result generate(String sheetId, String user) {
        if (roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, makes nothing: the generate reports 0.
            return new Result(0);
        }
        LocalDate today = sheets.today(sheetId, user);
        int made = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            String target = plan.getTargetSheet() != null ? plan.getTargetSheet() : sheetId;
            Long targetPerson = plan.getTargetSheet() == null ? Long.valueOf(plan.getPersonId())
                    : people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                            .flatMap(p -> people.findFirstBySheetIdAndNameIgnoreCase(target, p.getName()))
                            .map(Person::getId).orElse(null);
            if (targetPerson == null) {
                continue;
            }
            LocalDate last = plan.getEnd().isBefore(today) ? plan.getEnd() : today;
            List<PlanPause> planPauses = pauses.findByPlanIdOrderByIdAsc(plan.getId());
            for (LocalDate d : plan.dates(last)) {
                if (skipped(planPauses, d)) {
                    continue;
                }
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
                        Claim claim = claimService.add(target, user, targetPerson, plan.getAmount(), date, "");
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
