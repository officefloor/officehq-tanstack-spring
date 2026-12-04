package net.officefloor.hq.app.plans;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimRequest;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetParents;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * People's plans. A plan is an amount, a start date, every N days (1 or more) and an end date on or
 * after the start. Generating goes through every plan on the sheet in the order they were added and,
 * for each plan date (the start, then every N days) up to its end and the sheet's today that has no
 * claim from the plan yet, adds a DRAFT claim of the plan's amount dated that day with an empty note,
 * by the claim form's rules. A date the claim form refuses is skipped (nothing written) and tried
 * again on the next generate. A plan may name one of the sheet's descendants: its claims are then
 * made on that sheet for the person of the same name there (none when there is no such person), by
 * that sheet's rules and written in its audit; the plan still counts them.
 */
@Service
public class PlanService {

    private final PlanRepository plans;
    private final PlanClaimRepository planClaims;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final Audit audit;
    private final TransactionTemplate eachClaim;
    private final AccessService access;
    private final SheetParents parents;
    private final ClaimRepository claimStore;

    public PlanService(PlanRepository plans, PlanClaimRepository planClaims, PersonRepository people,
            ClaimService claims, SheetService sheets, Audit audit, PlatformTransactionManager transactionManager,
            AccessService access, SheetParents parents, ClaimRepository claimStore) {
        this.claimStore = claimStore;
        this.access = access;
        this.parents = parents;
        this.plans = plans;
        this.planClaims = planClaims;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.audit = audit;
        this.eachClaim = new TransactionTemplate(transactionManager);
        this.eachClaim.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<PlanView> views(String sheetId) {
        Map<Long, Long> made = planClaims.findBySheetId(sheetId).stream()
                .collect(Collectors.groupingBy(PlanClaim::getPlanId, Collectors.counting()));
        LocalDate today = sheets.today(sheetId);
        return plans.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> view(p, made.getOrDefault(p.getId(), 0L), today))
                .toList();
    }

    /** A just-added plan as the screen sees it: no claims made yet. */
    @Transactional(readOnly = true)
    public PlanView addedView(String sheetId, Plan plan) {
        return view(plan, 0, sheets.today(sheetId));
    }

    /** How many next plan dates a plan shows. */
    static final int NEXT_DATES = 5;

    static PlanView view(Plan p, long generated, LocalDate today) {
        String next = p.nextDates(today, NEXT_DATES).stream().map(LocalDate::toString).collect(Collectors.joining(", "));
        return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                p.getStart().toString(), p.getEvery(), p.getDay(), p.getEnd().toString(), generated, next, p.isPaused(),
                p.getChanges().stream().map(c -> new PlanChangeView(c.getChangedOn().toString(),
                        c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString())).toList());
    }

    /** Adds a plan to the person; an end before the start, or a date that is not one, is 400. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, PlanRequest request) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal amount = new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
        LocalDate start = dateOf(request.start());
        LocalDate end = dateOf(request.end());
        Integer every = wholeOrNull(request.every());
        Integer day = wholeOrNull(request.day());
        if ((every == null) == (day == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "give either every N days or a day of the month");
        }
        if (every != null && every < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "every must be a whole number, at least 1");
        }
        if (day != null && (day < 1 || day > 31)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "day must be a whole number, 1 to 31");
        }
        if (end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a plan's end cannot be before its start");
        }
        String target = request.sheet() == null || request.sheet().isBlank() ? null : request.sheet().strip();
        if (target != null && !parents.descendants(sheetId).contains(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, target + " is not a descendant of this sheet");
        }
        sheets.lock(sheetId);
        Plan plan = new Plan(sheetId, person.getId(), amount, start, every, day, end);
        plan.setTargetSheetId(target);
        Plan saved = plans.saveAndFlush(plan);
        audit.recordOnCommit("PLAN_ADDED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " amount=" + amount.toPlainString() + " start=" + start
                + (day != null ? " day=" + day : " every=" + every) + " end=" + end
                + (target != null ? " sheet=" + target : ""));
        return saved;
    }

    /**
     * Pauses ({@code paused} true) or resumes the plan from the sheet's today; pausing a paused plan
     * or resuming a running one is refused (409). Plan dates from the pause up to the resume are skipped.
     */
    @Transactional
    public PlanView setPaused(String sheetId, String user, long planId, boolean paused) {
        sheets.lock(sheetId);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
        if (plan.isPaused() == paused) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    paused ? "the plan is already paused" : "the plan is not paused");
        }
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        if (paused) {
            plan.pause(today);
        } else {
            plan.resume(today);
        }
        plans.saveAndFlush(plan);
        audit.recordOnCommit((paused ? "PLAN_PAUSED" : "PLAN_RESUMED") + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " start=" + plan.getStart());
        long made = planClaims.findBySheetId(sheetId).stream().filter(c -> c.getPlanId().equals(planId)).count();
        return view(plan, made, today);
    }

    /**
     * Changes the plan's amount from the sheet's today; the claims generated from then on are of the
     * new amount. The claims it already generated that are still DRAFT are each edited to the new
     * amount as the claim form would (CLAIM_EDITED, in the order they were generated); claims in any
     * other status keep theirs. Should the claim form refuse any of those edits, the whole change is
     * refused and nothing is written. A bad amount is refused (400 by validation).
     */
    @Transactional
    public PlanView changeAmount(String sheetId, String user, long planId, PlanAmountRequest request) {
        BigDecimal amount = new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
        sheets.lock(sheetId);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such plan"));
        Person person = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate today = sheets.today(sheetId);
        plan.changeAmount(today, amount);
        plans.saveAndFlush(plan);
        audit.recordOnCommit("PLAN_CHANGED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " start=" + plan.getStart() + " amount=" + amount.toPlainString());
        String claimSheet = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
        planClaims.findBySheetId(sheetId).stream()
                .filter(c -> c.getPlanId().equals(planId))
                .sorted(java.util.Comparator.comparing(PlanClaim::getId))
                .forEach(pc -> claimStore.findByIdAndSheetId(pc.getClaimId(), claimSheet)
                        .filter(c -> c.getStatus() == ClaimStatus.DRAFT)
                        .ifPresent(c -> claims.updateAmount(claimSheet, user, c.getId(), amount.toPlainString())));
        long made = planClaims.findBySheetId(sheetId).stream().filter(c -> c.getPlanId().equals(planId)).count();
        return view(plan, made, today);
    }

    /**
     * Makes the claims every plan on the sheet is due by the sheet's today; how many were made. Each
     * claim is added on its own, so one the claim form refuses leaves the others made.
     */
    public int generate(String sheetId, String user) {
        // a viewer changes nothing: the press goes through with every claim refused; so does
        // anyone on an archived sheet
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return 0;
        }
        LocalDate today = sheets.today(sheetId);
        int made = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            // a plan naming a descendant makes its claims there, for the person of the same name
            String claimSheet = plan.getTargetSheetId() == null ? sheetId : plan.getTargetSheetId();
            Long claimPerson = plan.getPersonId();
            if (!claimSheet.equals(sheetId)) {
                if (access.isViewer(claimSheet, user) || access.isArchived(claimSheet)) {
                    continue;
                }
                claimPerson = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                        .flatMap(p -> people.findBySheetIdAndNameKey(claimSheet, p.getNameKey()))
                        .map(Person::getId).orElse(null);
                if (claimPerson == null) {
                    continue;
                }
            }
            long personId = claimPerson;
            for (LocalDate day : plan.datesUpTo(today)) {
                if (planClaims.existsByPlanIdAndPlanOn(plan.getId(), day)) {
                    continue;
                }
                try {
                    eachClaim.executeWithoutResult(tx -> {
                        Claim claim = claims.add(claimSheet, user, personId,
                                new ClaimRequest(plan.getAmount().toPlainString(), day.toString(), "", null));
                        planClaims.saveAndFlush(new PlanClaim(sheetId, plan.getId(), claim.getId(), day));
                    });
                    made++;
                } catch (ResponseStatusException refused) {
                    // the claim form refuses this date now: skipped, tried again next time
                }
            }
        }
        return made;
    }

    private static Integer wholeOrNull(String text) {
        return text == null || text.isBlank() ? null : Integer.valueOf(text.strip());
    }

    private static LocalDate dateOf(String text) {
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
        }
    }
}
