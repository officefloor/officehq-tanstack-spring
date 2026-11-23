package net.officefloor.hq.app.plan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * People's plans, and the generate button that makes their DRAFT claims: for every plan on the
 * sheet, in the order they were added, a claim of the plan's amount for each plan date (the start,
 * then every N days; or a day of every month) up to the end and the sheet's today that the plan has not made one for yet.
 * Each claim is added by the claim form's rules, in its own transaction: a date the form refuses
 * is skipped, and tried again by the next generate.
 */
@Service
public class PlanService {

    private static final int MAX_INTEGER_DIGITS = 12;
    private static final int MAX_FRACTION_DIGITS = 2;

    private final PlanRepository plans;
    private final PlanClaimRepository planClaims;
    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final Audit audit;
    private final TransactionTemplate transactions;

    public PlanService(PlanRepository plans, PlanClaimRepository planClaims, PersonRepository people,
            ClaimService claims, SheetService sheets, Audit audit, PlatformTransactionManager transactionManager) {
        this.plans = plans;
        this.planClaims = planClaims;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    /** The sheet's plans, in the order they were added. */
    @Transactional(readOnly = true)
    public List<Plan> list(String sheetId) {
        return plans.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** How many claims each plan on the sheet has made, by plan id. */
    @Transactional(readOnly = true)
    public Map<Long, Integer> generated(String sheetId) {
        return countByPlan(planClaims.findBySheetId(sheetId));
    }

    /** How many claims each plan has made, by plan id, from the plan's claim links. */
    public static Map<Long, Integer> countByPlan(List<PlanClaim> links) {
        Map<Long, Integer> counts = new HashMap<>();
        for (PlanClaim l : links) {
            counts.merge(l.getPlanId(), 1, Integer::sum);
        }
        return counts;
    }

    /** Add a plan for a person: every N days, or monthly on a day of the month (exactly one of the
     *  two). Refused (400) for a bad amount (not above zero, or more than two decimals), an interval
     *  below 1, a day of the month outside 1 to 31, both or neither given, or an end before the
     *  start, or a sheet named that is not one of this sheet's descendants; like any change, refused to a
     *  viewer and on an archived sheet. */
    @Transactional
    public Plan add(String sheetId, String user, long personId, String amountText, LocalDate start, String everyText,
            String dayText, LocalDate end, String targetText) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        BigDecimal amount = amount(amountText);
        boolean hasEvery = everyText != null && !everyText.isBlank();
        boolean hasDay = dayText != null && !dayText.isBlank();
        if (hasEvery == hasDay) {
            throw refused("A plan runs either every N days or monthly on a day of the month");
        }
        Integer every = hasEvery ? every(everyText) : null;
        Integer day = hasDay ? dayOfMonth(dayText) : null;
        if (start == null || end == null) {
            throw refused("A plan needs a start and an end date");
        }
        if (end.isBefore(start)) {
            throw refused("A plan cannot end before it starts");
        }
        String target = targetText == null || targetText.isBlank() ? null : targetText.trim();
        if (target != null && (target.equals(sheetId) || !sheets.withDescendants(sheetId).contains(target))) {
            throw refused("A plan's sheet is one of this sheet's descendants");
        }
        Plan plan = new Plan(sheetId, person.getId(), amount, start, every, day, end, user);
        plan.setTargetSheetId(target);
        Plan saved = plans.saveAndFlush(plan);
        audit.recordOnCommit("PLAN_ADDED sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                + " amount=" + amount.toPlainString() + " start=" + start + (every != null ? " every=" + every : " day=" + day)
                + " end=" + end + (target != null ? " sheet=" + target : ""));
        return saved;
    }

    /** Change a plan's amount from the sheet's today: claims generated from then on are of the new
     *  amount, and the claims it made that are still DRAFT are edited to it as the claim form would
     *  (CLAIM_EDITED); claims in any other status keep theirs. Refused (400) for a bad amount (not above zero, or
     *  more than two decimals); like any change, refused to a viewer and on an archived sheet.
     *  Audited as PLAN_CHANGED. */
    @Transactional
    public Plan changeAmount(String sheetId, String user, long planId, String amountText) {
        sheets.lock(sheetId, user);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such plan"));
        BigDecimal amount = amount(amountText);
        LocalDate today = sheets.today(sheetId);
        plan.changeAmount(today != null ? today : LocalDate.now(), amount);
        Plan saved = plans.saveAndFlush(plan);
        String name = people.findByIdAndSheetId(plan.getPersonId(), sheetId).map(Person::getName).orElse("");
        audit.recordOnCommit("PLAN_CHANGED sheet=" + sheetId + " by=" + user + " name=" + name
                + " start=" + plan.getStart() + " amount=" + amount.toPlainString());
        // The plan's claims still DRAFT take the new amount, each edited as the claim form would edit
        // it (CLAIM_EDITED), oldest plan date first; a draft the form refuses refuses the whole change.
        String claimSheet = plan.getTargetSheetId() != null ? plan.getTargetSheetId() : sheetId;
        Map<Long, Claim> byId = new HashMap<>();
        for (Claim c : claims.list(claimSheet)) {
            byId.put(c.getId(), c);
        }
        List<PlanClaim> links = new java.util.ArrayList<>(planClaims.findBySheetId(sheetId));
        links.sort(java.util.Comparator.comparing(PlanClaim::getPlanDate).thenComparing(PlanClaim::getId));
        for (PlanClaim link : links) {
            if (!link.getPlanId().equals(plan.getId())) {
                continue;
            }
            Claim claim = byId.get(link.getClaimId());
            if (claim == null || claim.getStatus() != ClaimStatus.DRAFT || claim.getAmount().compareTo(amount) == 0) {
                continue;
            }
            claims.update(claimSheet, user, claim.getId(), amount, claim.getDate(), claim.getNote(),
                    claim.getCorrects(), claim.getRef(), claim.getTags());
        }
        return saved;
    }

    /** Pause (on) or resume (off) a plan on the sheet's today. Refused (400) to pause a paused plan
     *  or resume a running one; like any change, refused to a viewer and on an archived sheet.
     *  Audited as PLAN_PAUSED or PLAN_RESUMED. */
    @Transactional
    public Plan setPaused(String sheetId, String user, long planId, boolean paused) {
        sheets.lock(sheetId, user);
        Plan plan = plans.findById(planId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such plan"));
        if (plan.isPaused() == paused) {
            throw refused(paused ? "The plan is already paused" : "The plan is not paused");
        }
        LocalDate today = sheets.today(sheetId);
        if (paused) {
            plan.pause(today);
        } else {
            plan.resume(today);
        }
        Plan saved = plans.saveAndFlush(plan);
        String name = people.findByIdAndSheetId(plan.getPersonId(), sheetId).map(Person::getName).orElse("");
        audit.recordOnCommit((paused ? "PLAN_PAUSED" : "PLAN_RESUMED") + " sheet=" + sheetId + " by=" + user
                + " name=" + name + " start=" + plan.getStart());
        return saved;
    }

    /** Make every plan's due DRAFT claims; answers how many were made. Not one transaction: each
     *  claim is added (or refused and skipped) in its own. A date a pause skips is not due. The
     *  claim form refuses a viewer, and anyone on an archived sheet, so their generate makes none
     *  (0) and writes nothing. */
    public int generate(String sheetId, String user) {
        LocalDate today = sheets.today(sheetId);
        if (today == null) {
            return 0;
        }
        int made = 0;
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            // A plan naming a descendant makes its claims there, for the person of the same name
            // (none when there is no such person), by that sheet's rules and in its audit.
            String claimSheet = plan.getTargetSheetId() != null ? plan.getTargetSheetId() : sheetId;
            Long claimPerson = plan.getPersonId();
            if (plan.getTargetSheetId() != null) {
                java.util.Optional<Person> same = people.findByIdAndSheetId(plan.getPersonId(), sheetId)
                        .flatMap(p -> people.findBySheetIdAndNameIgnoreCase(claimSheet, p.getName()));
                if (same.isEmpty()) {
                    continue;
                }
                claimPerson = same.get().getId();
            }
            long personId = claimPerson;
            LocalDate last = plan.getEnd().isBefore(today) ? plan.getEnd() : today;
            for (LocalDate day : plan.datesUpTo(last)) {
                if (planClaims.existsByPlanIdAndPlanDate(plan.getId(), day)) {
                    continue;
                }
                LocalDate date = day;
                try {
                    transactions.executeWithoutResult(status -> {
                        Claim claim = claims.add(claimSheet, user, personId, plan.getAmount(), date, "");
                        planClaims.saveAndFlush(new PlanClaim(sheetId, plan.getId(), date, claim.getId()));
                    });
                    made++;
                } catch (ResponseStatusException | DataIntegrityViolationException e) {
                    // The claim form refuses this date for now: skipped, tried again next time.
                }
            }
        }
        return made;
    }

    private static BigDecimal amount(String text) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            throw refused("Not an amount");
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        int fraction = Math.max(stripped.scale(), 0);
        int integer = stripped.precision() - stripped.scale();
        if (amount.signum() <= 0 || fraction > MAX_FRACTION_DIGITS || integer > MAX_INTEGER_DIGITS) {
            throw refused("An amount is above zero with at most two decimals");
        }
        return amount.setScale(2);
    }

    private static int every(String text) {
        int every;
        try {
            every = Integer.parseInt(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            throw refused("Every is a whole number of days");
        }
        if (every < 1) {
            throw refused("Every is at least 1 day");
        }
        return every;
    }

    private static int dayOfMonth(String text) {
        int day;
        try {
            day = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw refused("The day of the month is a whole number");
        }
        if (day < 1 || day > 31) {
            throw refused("The day of the month is 1 to 31");
        }
        return day;
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
