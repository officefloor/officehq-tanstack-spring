package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.LinkedHashMap;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimShareService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.sheet.DatedSettings;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What is due at the rate of each person's grade. A claim's due is its amount times the rate in
 * force on the claim's date of the person's grade in force on that date, divided by 100, rounded
 * half to even to two decimals; where no rate applies (none set, the date is before every from-date, or after the to-date of the rate that would apply) it is unknown (null). A settled
 * claim's due is fixed when it is settled and later rates do not change it. A claim bound by its
 * person's last statement keeps the due it showed then, late charge and floor included: while
 * bound its late charge no longer follows the sheet's today (a settled claim's fixed due still wins).
 * A PENDING claim (a clerk's settle above the clerk limit, awaiting a steward) is handled like an
 * OPEN one, except that no statement binds it: while PENDING it shows and totals its live figure.
 * A person's due-total is the sum of the (already rounded) dues of their OPEN, PENDING and SETTLED claims,
 * skipping unknown ones; 0.00 with nothing that counts. When the person's grade in force on the
 * sheet's today has no rate on the sheet's today their due-total is unknown (null, shown n/a),
 * unless a counted settled or stated claim, one priced at another grade (the one in force on its
 * date), or one dated on or before today priced at a rate that has since ended, keeps a figure: then it is the sum of the figures there are. The sheet's due-total is everyone's due-total added up,
 * skipping unknown ones, leaving out the single highest and single lowest when three or more people
 * have a known due-total. A period's due-total is the sum of the dues of the claims whose
 * date falls in it and that counted at the end of the period's last day, skipping unknown ones; 0.00 with
 * none. A claim counts for a period by the status its status log records for it at the end of the
 * period's last day (a claim added after then does not count); the figure is its due as shown now, and a
 * claim deferred on the sheet's today or left out by a retirement is left out as in the live totals. A person's
 * due-total for a period is the sum of the dues of their claims so counted dated in it (not capped). Closing a period fixes every person's
 * figure for it; a person added later shows 0.00 for it; reopening makes them live again. A
 * period's due-total is always the sum of the people's figures for it. A hold (a person's or a
 * claim's) leaves every claim in these totals. From the day a person's retirement date is reached (the sheet's
 * today on or after it) all their OPEN and PENDING claims count in none of these totals (each claim
 * still shows its due), unless a statement binds them. A claim's live due (not settled, not bound by a statement) is
 * its floored figure (the greater of the floor in force on its date and its rate figure) plus the
 * late charge worked out on that floored figure; the floor is applied first. A bound claim's due is the due it showed when its statement was taken.
 * Settled and closed-period figures keep what they were fixed at.
 * <p>
 * A person's due-total plus their cut total (their cuts across the balanced pools, as shown) is
 * at most the cap (blank: none) in force on the date of their latest claim that counts (with none,
 * on the sheet's today): their due-total is held to the cap less their cut total
 * (not below 0.00); when the sum of their figures is above that, their due-total is that and their
 * excess the difference; otherwise their excess is 0.00. A due-total of n/a is not capped. Everything that adds up due-totals uses the capped one.
 * <p>
 * A claim's due-by is fixed when it is created: its date plus the terms (days) in force on that
 * date (the person's own terms, else their grade's, else the sheet's). Later changes to the terms or the
 * claim's date do not move it. A claim is overdue when it is OPEN
 * and its due-by is before the sheet's today. A person's overdue count and overdue-total are the
 * number and the summed dues (skipping unknown ones) of their overdue claims that count (so not
 * those a retirement leaves out); the sheet's count is everyone's added up, and its overdue-total is
 * everyone's added up leaving out the single highest and single lowest when there are three or more
 * people.
 * <p>
 * An overdue claim's due gains, for each full 30 days past its due-by, the late percent in force on
 * that boundary date (the due-by plus 30, 60, 90 ... days) of its floored figure plus the charges of the boundaries before it
 * (the charge compounds), each rounded like a due and added on top; a
 * boundary whose percent is 0.00 adds nothing. While no statement binds the claim the charge follows the sheet's
 * today; a statement binds it as shown (and the next statement rebinds that bound figure); settling freezes it into the settled due. Overdue-totals include it.
 * <p>
 * A correction (a claim with a negative amount) is due its amount times the rate, rounded like
 * any claim, with no floor and no late charge; it counts in every total like any claim.
 * <p>
 * A claim deferred on the sheet's today (OPEN, with a deferred-until date today has not reached)
 * counts in none of these totals and is not overdue (it still shows its live due); from that date
 * on it is an OPEN claim like any other.
 * <p>
 * Rounding follows the sheet's policy date (blank: the sheet's today): a claim dated before it
 * rounds half up, one dated on or after it half to even, in every rounding of its live figures
 * (the rate step and the late charge). A correction rounds by the date of the claim it corrects.
 * Settled and stated figures keep what they were fixed at.
 * <p>
 * A person's recent settled figure is the sum of the frozen (settled) dues of their SETTLED claims
 * dated within the 90 days up to and including the sheet's today; 0.00 with none. A person's
 * backing is the sum of each patron's recent settled figure times their share divided by 100.
 * <p>
 * A shared claim's counted due is split: each holder's part is the claim's amount times their share
 * divided by 100, times the rate of the holder's own grade in force on the claim's date divided by
 * 100, rounded like the claim (0.00 when their grade has no rate); a SETTLED claim keeps its parts
 * as frozen (its frozen due times the share divided by 100, rounded half to even). The claim's own
 * person keeps the due less the holders' parts.
 * Each person's due-total, settled-total and open-total count their part (a part keeps the holder's
 * due-total known); the claim's other figures (overdue, aged, periods, tags, months) stay with its person.
 * <p>
 * A person's settled-total is the sum of the dues of their counted SETTLED claims (at their frozen
 * figures, corrections included) and their open-total the sum of the dues of their counted OPEN and
 * PENDING claims (so a deferred or retired-and-excluded claim is left out, as from the
 * due-total), skipping unknown ones; both 0.00 when their due-total is n/a. The two add up to the
 * person's due-total before the cap. The sheet's settled-total and open-total are everyone's added
 * up (0.00 counting as a figure), leaving out the single highest and lowest when three or more people
 * have one (the trim).
 * <p>
 * For every tag ever used on the sheet's claims, its due-total is the sum of the dues of the counted
 * claims carrying it (a claim with two tags counts in both), skipping unknown ones; 0.00 with none.
 * <p>
 * For every calendar month (yyyy-mm) that any claim on the sheet is dated in, its due-total is the
 * sum of the dues of the counted claims dated in it, skipping unknown ones; 0.00 with none.
 * <p>
 * The classic summary: a period's classic due-total is worked out like its due-total (claims by the
 * period their due-by falls in, a claim deferred on the sheet's today or left out by a retirement left out),
 * except that each claim counts by its status now (OPEN, PENDING and SETTLED count); a closed period
 * shows the figure fixed when it closed. The sheet's classic due-total is everyone's due-total added
 * up, skipping unknown ones, with no trimming.
 * <p>
 * A person's carried figure for a period is the sum of the dues of their claims that belong to a
 * period (as for the period figures) ending before this period starts and that were OPEN or
 * PENDING at the end of this period's last day by their status log, left out by a retirement or a
 * deferral as in the period figures; 0.00 with none. A closed or soft-closed period shows each
 * person's carried figure fixed when it closed (0.00 for a person with none fixed); reopening makes
 * it live again. Opening balances pasted for a person and period add to the live carried figure.
 */
@Service
public class DueService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * Due by claim id and due-total by person id (null where the grade has no rate), the sheet's
     * due-total, and due-total by period name (periods by from-date).
     */
    public record Dues(Map<Long, BigDecimal> claims, Map<Long, BigDecimal> people, BigDecimal total,
            Map<String, BigDecimal> periods, Map<Long, Overdue> overdue, Map<Long, OverdueTotals> peopleOverdue,
            OverdueTotals totalOverdue, Map<Long, BigDecimal> figures, Map<Long, BigDecimal> excess,
            Map<Long, Map<String, BigDecimal>> peoplePeriods, Map<Long, Boolean> active,
            Map<Long, BigDecimal> settledRecent, Map<Long, Aged> aged, Map<Long, BigDecimal> settled,
            Map<Long, BigDecimal> open, BigDecimal settledTotal, BigDecimal openTotal,
            Map<String, BigDecimal> tags, Map<String, BigDecimal> months,
            Map<String, BigDecimal> classicPeriods, BigDecimal classicTotal,
            Map<Long, Map<String, BigDecimal>> peopleCarried, Aged agedTotal,
            Map<Long, BigDecimal> scoreSettled) {

        /**
         * Each person's score, by person id: their settled figures (the dues of their counted
         * SETTLED claims that correct nothing) divided by 100, minus 5 for every counted claim of theirs that is overdue,
         * rounded half to even to a whole number.
         */
        public Map<Long, BigDecimal> scores() {
            Map<Long, BigDecimal> out = new LinkedHashMap<>();
            scoreSettled.forEach((id, s) -> {
                OverdueTotals o = peopleOverdue.getOrDefault(id, OverdueTotals.NONE);
                out.put(id, s.movePointLeft(2).subtract(BigDecimal.valueOf(5L * o.count()))
                        .setScale(0, RoundingMode.HALF_EVEN));
            });
            return out;
        }
    }

    /**
     * A person's counted OPEN and PENDING claims' dues split by the claim's age on the sheet's today
     * (days from its date): 0 to 30 (also claims dated after today), 31 to 60, and 61 or more.
     */
    public record Aged(BigDecimal upTo30, BigDecimal upTo60, BigDecimal over60) {
        static final Aged NONE = new Aged(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2));

        Aged plus(long days, BigDecimal due) {
            if (days <= 30) {
                return new Aged(upTo30.add(due), upTo60, over60);
            }
            if (days <= 60) {
                return new Aged(upTo30, upTo60.add(due), over60);
            }
            return new Aged(upTo30, upTo60, over60.add(due));
        }

        /** Both added up, bucket by bucket. */
        Aged plus(Aged other) {
            return new Aged(upTo30.add(other.upTo30), upTo60.add(other.upTo60), over60.add(other.over60));
        }
    }

    /**
     * How many days up to and including the sheet's today a SETTLED claim's frozen figure counts in
     * its person's recent settled figure (which their patrons' backing weighs by share).
     */
    static final int SETTLED_RECENT_DAYS = 90;

    /** How many days up to and including the sheet's today a claim makes its person active for. */
    static final int ACTIVE_DAYS = 30;

    /** A claim's due-by and whether it is overdue. */
    public record Overdue(LocalDate dueBy, boolean overdue) {
    }

    /** How many counted claims are overdue and the sum of their (known) dues. */
    public record OverdueTotals(int count, BigDecimal total) {
        static final OverdueTotals NONE = new OverdueTotals(0, BigDecimal.ZERO.setScale(2));

        OverdueTotals plus(BigDecimal due) {
            return new OverdueTotals(count + 1, due == null ? total : total.add(due));
        }

        OverdueTotals plus(OverdueTotals other) {
            return new OverdueTotals(count + other.count, total.add(other.total));
        }
    }

    private final PersonService people;
    private final ClaimService claims;
    private final RateService rates;
    private final PeriodService periods;
    private final SheetService sheets;
    private final net.officefloor.hq.app.opening.OpeningService openings;
    private final ClaimShareService shares;
    private final net.officefloor.hq.app.pool.PoolService pools;

    public DueService(PersonService people, ClaimService claims, RateService rates, PeriodService periods,
            SheetService sheets, net.officefloor.hq.app.opening.OpeningService openings, ClaimShareService shares,
            net.officefloor.hq.app.pool.PoolService pools) {
        this.pools = pools;
        this.shares = shares;
        this.sheets = sheets;
        this.openings = openings;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.periods = periods;
    }

    @Transactional(readOnly = true)
    public Dues dues(String sheet) {
        return dues(sheet, null, null);
    }

    /**
     * How many claims belong to each period, by period name (periods by from-date): the claims whose
     * due-by falls in the period, whatever their status except VOID and DELETED; 0 with none.
     */
    @Transactional(readOnly = true)
    public Map<String, Integer> periodClaimCounts(String sheet) {
        List<Period> sheetPeriods = periods.list(sheet);
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Period p : sheetPeriods) {
            out.put(p.getName(), 0);
        }
        for (Claim c : claims.list(sheet)) {
            if (c.getStatus() == ClaimStatus.VOID || c.getStatus() == ClaimStatus.DELETED || c.getDueBy() == null) {
                continue;
            }
            Period in = PeriodService.of(sheetPeriods, c.getDueBy());
            if (in != null) {
                out.merge(in.getName(), 1, Integer::sum);
            }
        }
        return out;
    }

    /**
     * What the rate preview reports: how many OPEN and PENDING claims of people on the grade (the
     * one in force on the claim's date) would show a different due were {@code pct} that grade's
     * rate on every date, and the sum of the differences (new due minus current due). A claim bound
     * by a statement keeps its figure, so it does not change. Nothing is saved.
     */
    public record Preview(int count, BigDecimal diff) {
    }

    @Transactional(readOnly = true)
    public Preview preview(String sheet, Grade grade, BigDecimal pct) {
        Dues now = dues(sheet, null, null);
        Dues then = dues(sheet, grade, pct);
        Map<Long, Person> personOf = new HashMap<>();
        for (Person p : people.list(sheet)) {
            personOf.put(p.getId(), p);
        }
        int count = 0;
        BigDecimal diff = BigDecimal.ZERO.setScale(2);
        for (Claim c : claims.list(sheet)) {
            Person owner = personOf.get(c.getPersonId());
            if (!c.getStatus().isOpen() || c.isBound() || owner == null || owner.gradeOn(c.getDate()) != grade) {
                continue;
            }
            BigDecimal before = now.claims().get(c.getId());
            BigDecimal after = then.claims().get(c.getId());
            boolean same = before == null ? after == null : after != null && before.compareTo(after) == 0;
            if (same) {
                continue;
            }
            count++;
            diff = diff.add(after == null ? BigDecimal.ZERO : after).subtract(before == null ? BigDecimal.ZERO : before);
        }
        return new Preview(count, diff.setScale(2));
    }

    /** The dues, with {@code pct} standing in for the grade's rate on every date when a grade is given. */
    private Dues dues(String sheet, Grade overGrade, BigDecimal overPct) {
        Map<Grade, BigDecimal> rateOf = rates.current(sheet);
        RateService.Rates rated = rates.rates(sheet);
        java.util.function.BiFunction<Grade, Claim, BigDecimal> rateOn = (g, c) -> overGrade != null
                && g == overGrade ? overPct : rated.on(g, c.getDate(), c.getAddedSeq());
        DatedSettings settings = sheets.settings(sheet);
        LocalDate today = sheets.today(sheet);
        LocalDate policyDate = sheets.policyDate(sheet);
        List<Claim> sheetClaims = claims.list(sheet);
        Map<String, LocalDate> dateOfNumber = new HashMap<>();
        for (Claim c : sheetClaims) {
            if (c.getNumber() != null) {
                dateOfNumber.putIfAbsent(c.getPersonId() + "#" + c.getNumber(), c.getDate());
            }
        }
        Map<Long, BigDecimal> figures = new LinkedHashMap<>();
        Map<Long, Overdue> overdue = new LinkedHashMap<>();
        Map<Long, OverdueTotals> overdueOf = new HashMap<>();
        Map<Long, Person> personOf = new HashMap<>();
        List<Person> persons = people.list(sheet);
        for (Person p : persons) {
            personOf.put(p.getId(), p);
        }
        Map<Long, BigDecimal> claimDue = new LinkedHashMap<>();
        Map<Long, LocalDate> latestOf = new HashMap<>();
        Map<Long, BigDecimal> sumOf = new HashMap<>();
        Set<Long> keepsSettled = new HashSet<>();
        Set<Long> activeIds = new HashSet<>();
        LocalDate activeFrom = today.minusDays(ACTIVE_DAYS - 1);
        LocalDate settledFrom = today.minusDays(SETTLED_RECENT_DAYS - 1);
        Map<Long, BigDecimal> settledRecentOf = new HashMap<>();
        Map<Long, Aged> agedOf = new HashMap<>();
        Map<Long, BigDecimal> settledOf = new HashMap<>();
        Map<Long, BigDecimal> scoreSettledOf = new HashMap<>();
        Map<Long, BigDecimal> openOf = new HashMap<>();
        List<Period> sheetPeriods = periods.list(sheet);
        Map<Long, Map<String, BigDecimal>> personPeriodDue = new LinkedHashMap<>();
        for (Person p : persons) {
            Map<String, BigDecimal> byPeriod = new LinkedHashMap<>();
            for (Period period : sheetPeriods) {
                byPeriod.put(period.getName(), BigDecimal.ZERO.setScale(2));
            }
            personPeriodDue.put(p.getId(), byPeriod);
        }
        Map<Long, Map<String, BigDecimal>> personCarried = new LinkedHashMap<>();
        for (Person p : persons) {
            Map<String, BigDecimal> byPeriod = new LinkedHashMap<>();
            for (Period period : sheetPeriods) {
                byPeriod.put(period.getName(), BigDecimal.ZERO.setScale(2));
            }
            personCarried.put(p.getId(), byPeriod);
        }
        // opening balances add to the live carried figures
        Map<Long, Map<Long, BigDecimal>> openingOf = openings.totals(sheet);
        for (Period period : sheetPeriods) {
            for (Map.Entry<Long, Map<String, BigDecimal>> e : personCarried.entrySet()) {
                Map<Long, BigDecimal> mine = openingOf.get(e.getKey());
                BigDecimal amount = mine == null ? null : mine.get(period.getId());
                if (amount != null) {
                    e.getValue().merge(period.getName(), amount, BigDecimal::add);
                }
            }
        }
        Map<String, BigDecimal> classicPeriodDue = new LinkedHashMap<>();
        for (Period period : sheetPeriods) {
            classicPeriodDue.put(period.getName(), BigDecimal.ZERO.setScale(2));
        }
        Map<Long, List<ClaimLogEntry>> logs = claims.logs(sheet);
        Map<Long, List<ClaimShareService.Holder>> holdersOf = shares.holders(sheet);
        Map<String, BigDecimal> tagDue = new java.util.TreeMap<>();
        for (String tag : claims.tagsUsed(sheet)) {
            tagDue.put(tag, BigDecimal.ZERO.setScale(2));
        }
        Map<String, BigDecimal> monthDue = new java.util.TreeMap<>();
        for (Claim c : sheetClaims) {
            monthDue.putIfAbsent(c.getDate().toString().substring(0, 7), BigDecimal.ZERO.setScale(2));
        }
        for (Claim c : sheetClaims) {
            LocalDate roundsBy = c.getCorrects() == null ? c.getDate()
                    : dateOfNumber.getOrDefault(c.getPersonId() + "#" + c.getCorrects(), c.getDate());
            RoundingMode mode = rounding(settings, roundsBy, policyDate);
            BigDecimal fixed = c.getSettledDue() != null ? c.getSettledDue()
                    : c.isBound() ? c.getStatedDue() : null;
            BigDecimal live = fixed != null || c.isBound() ? null
                    : due(c.getAmount(), rateOn.apply(personOf.get(c.getPersonId()).gradeOn(c.getDate()), c), mode);
            BigDecimal figure = fixed != null || c.isBound() ? fixed : live;
            figures.put(c.getId(), figure);
            LocalDate dueBy = c.getDueBy();
            LocalDate lateFrom = settings.lateFrom(personOf.get(c.getPersonId()).gradeOn(c.getDate()), c.getDate(), dueBy);
            boolean late = c.getStatus().isOpen() && !c.isDeferredOn(today) && lateFrom.isBefore(today);
            BigDecimal due = c.getSettledDue() != null || c.isCorrection() || c.isBound() ? figure
                    : late && !c.isWaived()
                            ? withLateCharge(floored(figure, settings.floorOn(c.getDate())), settings::latePctOn, lateFrom, today, mode)
                            : floored(figure, settings.floorOn(c.getDate()));
            claimDue.put(c.getId(), due);
            boolean counted = ClaimService.counts(c, personOf.get(c.getPersonId()), today);
            if (counted) {
                latestOf.merge(c.getPersonId(), c.getDate(), (a, b) -> a.isAfter(b) ? a : b);
            }
            if (counted && c.getStatus().isOpen() && !c.getDate().isBefore(activeFrom)
                    && !c.getDate().isAfter(today)) {
                activeIds.add(c.getPersonId());
            }
            if (counted && c.getStatus().isOpen() && due != null) {
                long days = java.time.temporal.ChronoUnit.DAYS.between(c.getDate(), today);
                agedOf.put(c.getPersonId(), agedOf.getOrDefault(c.getPersonId(), Aged.NONE).plus(days, due));
            }
            if (c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null
                    && !c.getDate().isBefore(settledFrom) && !c.getDate().isAfter(today)) {
                settledRecentOf.merge(c.getPersonId(), c.getSettledDue(), BigDecimal::add);
            }
            Period in = PeriodService.of(sheetPeriods, c.getDueBy());
            if (in != null && due != null && c.getStatus().counts()
                    && !ClaimService.leftOutByRetirement(c, personOf.get(c.getPersonId()), today) && !c.isDeferredOn(today)) {
                classicPeriodDue.merge(in.getName(), due, BigDecimal::add);
            }
            if (in != null && due != null) {
                ClaimStatus atEnd = statusOn(logs.get(c.getId()), in.getTo());
                if (atEnd != null && atEnd.counts() && !ClaimService.leftOutByRetirement(c, personOf.get(c.getPersonId()), today)
                        && !c.isDeferredOn(today)) {
                    personPeriodDue.get(c.getPersonId()).merge(in.getName(), due, BigDecimal::add);
                }
            }
            if (in != null && due != null && !ClaimService.leftOutByRetirement(c, personOf.get(c.getPersonId()), today)
                    && !c.isDeferredOn(today)) {
                for (Period later : sheetPeriods) {
                    if (!in.getTo().isBefore(later.getFrom())) {
                        continue;
                    }
                    ClaimStatus atEnd = statusOn(logs.get(c.getId()), later.getTo());
                    if (atEnd != null && atEnd.isOpen()) {
                        personCarried.get(c.getPersonId()).merge(later.getName(), due, BigDecimal::add);
                    }
                }
            }
            overdue.put(c.getId(), new Overdue(dueBy, late));
            if (late && counted) {
                overdueOf.merge(c.getPersonId(), OverdueTotals.NONE.plus(due), OverdueTotals::plus);
            }
            if (counted && due != null) {
                java.util.Set<String> carried = new java.util.TreeSet<>(c.getTags());
                carried.addAll(personOf.get(c.getPersonId()).getTags());
                for (String tag : carried) {
                    tagDue.merge(tag, due, BigDecimal::add);
                }
                monthDue.merge(c.getDate().toString().substring(0, 7), due, BigDecimal::add);
                // each holder of a share takes their part; the claim's own person keeps the rest
                BigDecimal own = due;
                for (ClaimShareService.Holder h : holdersOf.getOrDefault(c.getId(), List.of())) {
                    if (!personOf.containsKey(h.personId())) {
                        continue;
                    }
                    BigDecimal part;
                    boolean partKnown = true;
                    if (c.getSettledDue() != null) {
                        // a settled claim keeps its parts as frozen with its due
                        part = due.multiply(h.share()).divide(HUNDRED, 2, RoundingMode.HALF_EVEN);
                    } else {
                        // the holder's part is worked out by the rate of their own grade on the claim's date
                        BigDecimal holderRate = rateOn.apply(personOf.get(h.personId()).gradeOn(c.getDate()), c);
                        partKnown = holderRate != null;
                        part = holderRate == null ? BigDecimal.ZERO.setScale(2)
                                : c.getAmount().multiply(h.share()).multiply(holderRate)
                                        .divide(HUNDRED.multiply(HUNDRED)).setScale(2, mode);
                    }
                    own = own.subtract(part);
                    sumOf.merge(h.personId(), part, BigDecimal::add);
                    (c.getStatus() == ClaimStatus.SETTLED ? settledOf : openOf).merge(h.personId(), part,
                            BigDecimal::add);
                    if (partKnown) {
                        keepsSettled.add(h.personId());
                    }
                }
                sumOf.merge(c.getPersonId(), own, BigDecimal::add);
                (c.getStatus() == ClaimStatus.SETTLED ? settledOf : openOf).merge(c.getPersonId(), own,
                        BigDecimal::add);
                if (c.getStatus() == ClaimStatus.SETTLED
                        && (c.getCorrects() == null || c.getCorrects().isBlank())) {
                    scoreSettledOf.merge(c.getPersonId(), due, BigDecimal::add);
                }
                Person owner = personOf.get(c.getPersonId());
                if (fixed != null || owner.gradeOn(c.getDate()) != owner.gradeOn(today)
                        || !c.getDate().isAfter(today)) {
                    keepsSettled.add(c.getPersonId());
                }
            }
        }
        Map<Long, Map<Long, BigDecimal>> fixed = periods.fixedPersonTotals(sheetPeriods);
        Map<Long, Map<Long, BigDecimal>> fixedCarried = periods.fixedPersonCarried(sheetPeriods);
        for (Period p : sheetPeriods) {
            Map<Long, BigDecimal> carriedOf = fixedCarried.get(p.getId());
            Map<Long, BigDecimal> totalsOf = fixed.get(p.getId());
            if (carriedOf == null) {
                continue;
            }
            for (Map.Entry<Long, Map<String, BigDecimal>> e : personCarried.entrySet()) {
                boolean hasRow = totalsOf != null && totalsOf.containsKey(e.getKey());
                BigDecimal v = carriedOf.get(e.getKey());
                if (v != null) {
                    e.getValue().put(p.getName(), v.setScale(2));
                } else if (!hasRow) {
                    // a person with no row for a fixed period shows 0.00 for it
                    e.getValue().put(p.getName(), BigDecimal.ZERO.setScale(2));
                }
            }
        }
        Map<String, BigDecimal> periodDue = new LinkedHashMap<>();
        for (Period p : sheetPeriods) {
            Map<Long, BigDecimal> fixedOf = fixed.get(p.getId());
            BigDecimal sum = BigDecimal.ZERO.setScale(2);
            for (Map.Entry<Long, Map<String, BigDecimal>> e : personPeriodDue.entrySet()) {
                BigDecimal v = fixedOf == null ? e.getValue().get(p.getName())
                        : fixedOf.getOrDefault(e.getKey(), BigDecimal.ZERO).setScale(2);
                e.getValue().put(p.getName(), v);
                sum = sum.add(v);
            }
            periodDue.put(p.getName(), sum);
            if (fixedOf != null) {
                classicPeriodDue.put(p.getName(), sum);
            }
        }
        Map<Long, BigDecimal> peopleDue = new LinkedHashMap<>();
        Map<Long, BigDecimal> excess = new LinkedHashMap<>();
        Map<Long, BigDecimal> cutOf = null; // worked out only once a cap is in force for someone
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        Map<Long, OverdueTotals> peopleOverdue = new LinkedHashMap<>();
        OverdueTotals totalOverdue = OverdueTotals.NONE;
        for (Person p : persons) {
            OverdueTotals o = overdueOf.getOrDefault(p.getId(), OverdueTotals.NONE);
            peopleOverdue.put(p.getId(), o);
            totalOverdue = totalOverdue.plus(o);
            BigDecimal due = rateOf.get(p.gradeOn(today)) == null && !keepsSettled.contains(p.getId())
                    ? null
                    : sumOf.getOrDefault(p.getId(), BigDecimal.ZERO.setScale(2));
            BigDecimal over = BigDecimal.ZERO.setScale(2);
            // the cap in force on the date of the person's latest claim that counts (none: today)
            BigDecimal cap = settings.capOn(latestOf.getOrDefault(p.getId(), today));
            if (cap != null && cutOf == null) {
                cutOf = cutTotals(sheet);
            }
            BigDecimal limit = cap == null ? null
                    : cap.subtract(cutOf.getOrDefault(p.getId(), BigDecimal.ZERO)).max(BigDecimal.ZERO).setScale(2);
            if (due != null && limit != null && due.compareTo(limit) > 0) {
                over = due.subtract(limit).setScale(2);
                due = limit;
            }
            peopleDue.put(p.getId(), due);
            excess.put(p.getId(), over);
            if (due != null) {
                total = total.add(due);
            }
        }
        BigDecimal classicTotal = total;
        total = trimmed(peopleDue.values());
        List<BigDecimal> overdueFigures = new ArrayList<>();
        peopleOverdue.values().forEach(o -> overdueFigures.add(o.total()));
        totalOverdue = new OverdueTotals(totalOverdue.count(), trimmed(overdueFigures));
        Map<Long, Boolean> active = new LinkedHashMap<>();
        Map<Long, BigDecimal> settledRecent = new LinkedHashMap<>();
        Map<Long, Aged> aged = new LinkedHashMap<>();
        Map<Long, BigDecimal> settled = new LinkedHashMap<>();
        Map<Long, BigDecimal> scoreSettled = new LinkedHashMap<>();
        Map<Long, BigDecimal> open = new LinkedHashMap<>();
        BigDecimal settledTotal = BigDecimal.ZERO.setScale(2);
        BigDecimal openTotal = BigDecimal.ZERO.setScale(2);
        Aged agedTotal = Aged.NONE;
        for (Person p : persons) {
            boolean known = peopleDue.get(p.getId()) != null;
            BigDecimal s = known ? settledOf.getOrDefault(p.getId(), BigDecimal.ZERO).setScale(2)
                    : BigDecimal.ZERO.setScale(2);
            BigDecimal o = known ? openOf.getOrDefault(p.getId(), BigDecimal.ZERO).setScale(2)
                    : BigDecimal.ZERO.setScale(2);
            settled.put(p.getId(), s);
            scoreSettled.put(p.getId(), known
                    ? scoreSettledOf.getOrDefault(p.getId(), BigDecimal.ZERO).setScale(2)
                    : BigDecimal.ZERO.setScale(2));
            open.put(p.getId(), o);
            settledTotal = settledTotal.add(s);
            openTotal = openTotal.add(o);
            aged.put(p.getId(), agedOf.getOrDefault(p.getId(), Aged.NONE));
            agedTotal = agedTotal.plus(aged.get(p.getId()));
            active.put(p.getId(), activeIds.contains(p.getId()));
            settledRecent.put(p.getId(), settledRecentOf.getOrDefault(p.getId(), BigDecimal.ZERO).setScale(2));
        }
        settledTotal = trimmed(settled.values());
        openTotal = trimmed(open.values());
        return new Dues(claimDue, peopleDue, total, periodDue, overdue, peopleOverdue, totalOverdue, figures, excess,
                personPeriodDue, active, settledRecent, aged, settled, open, settledTotal, openTotal, tagDue,
                monthDue, classicPeriodDue, classicTotal, personCarried, agedTotal, scoreSettled);
    }

    /**
     * A person's claims as they stood at the end of a date: each claim's figure (the rate figure, the
     * stated figure where bound, the settled due where settled; null where unknown) and due, which
     * of them counted, and the person's due-total then (null: n/a).
     */
    public record AsOf(Map<Long, BigDecimal> figures, Map<Long, BigDecimal> dues, Set<Long> counted,
            BigDecimal dueTotal) {
    }

    /**
     * The person's claims as they stood at the end of {@code asOf}: only the changes made while the
     * sheet's today was on or before that date count (a claim's status and settled due by its
     * status log, the rates and dated settings set, the holds put on and the retirement), and that
     * date stands in for the sheet's today in every figure. {@code bound} holds the claims bound by a
     * statement then, with their stated figures. A claim not yet added then is left out.
     */
    @Transactional(readOnly = true)
    public AsOf asOf(String sheet, Person person, LocalDate asOf, Map<Long, BigDecimal> bound) {
        RateService.Rates dated = rates.ratesAsOf(sheet, asOf);
        DatedSettings settings = sheets.settingsAsOf(sheet, asOf);
        LocalDate policyDate = sheets.policyDateSet(sheet);
        if (policyDate == null) {
            policyDate = asOf;
        }
        List<Claim> sheetClaims = claims.list(sheet);
        Map<String, LocalDate> dateOfNumber = new HashMap<>();
        for (Claim c : sheetClaims) {
            if (c.getNumber() != null) {
                dateOfNumber.putIfAbsent(c.getPersonId() + "#" + c.getNumber(), c.getDate());
            }
        }
        Map<Long, List<ClaimLogEntry>> logs = claims.logs(sheet);
        Map<Long, BigDecimal> figures = new LinkedHashMap<>();
        Map<Long, BigDecimal> dues = new LinkedHashMap<>();
        Set<Long> counted = new HashSet<>();
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        boolean keeps = false;
        LocalDate latest = null;
        for (Claim c : sheetClaims) {
            if (!c.getPersonId().equals(person.getId())) {
                continue;
            }
            ClaimLogEntry last = null;
            List<ClaimLogEntry> log = logs.get(c.getId());
            if (log != null) {
                for (ClaimLogEntry e : log) {
                    if (!e.getOn().isAfter(asOf)) {
                        last = e;
                    }
                }
            }
            if (last == null) {
                continue; // not yet added then
            }
            ClaimStatus status = last.getStatus();
            LocalDate roundsBy = c.getCorrects() == null ? c.getDate()
                    : dateOfNumber.getOrDefault(c.getPersonId() + "#" + c.getCorrects(), c.getDate());
            RoundingMode mode = rounding(settings, roundsBy, policyDate);
            BigDecimal settledDue = status == ClaimStatus.SETTLED ? last.getDue() : null;
            boolean isBound = bound.containsKey(c.getId());
            BigDecimal fixed = settledDue != null ? settledDue : isBound ? bound.get(c.getId()) : null;
            BigDecimal figure = fixed != null || isBound ? fixed
                    : due(c.getAmount(), dated.on(person.gradeOn(c.getDate()), c.getDate(), c.getAddedSeq()), mode);
            figures.put(c.getId(), figure);
            boolean deferred = status.counts() && !isBound && c.getDeferredUntil() != null
                    && asOf.isBefore(c.getDeferredUntil());
            LocalDate lateFrom = settings.lateFrom(person.gradeOn(c.getDate()), c.getDate(), c.getDueBy());
            boolean late = status.isOpen() && !deferred && lateFrom.isBefore(asOf);
            BigDecimal due = settledDue != null || c.isCorrection() || isBound ? figure
                    : late && !c.isWaivedAsOf(asOf)
                            ? withLateCharge(floored(figure, settings.floorOn(c.getDate())), settings::latePctOn, lateFrom, asOf, mode)
                            : floored(figure, settings.floorOn(c.getDate()));
            dues.put(c.getId(), due);
            boolean leftOut = status.isOpen() && !isBound && person.isRetiredAsOf(asOf);
            if (status.counts() && !leftOut && !deferred) {
                counted.add(c.getId());
                if (latest == null || c.getDate().isAfter(latest)) {
                    latest = c.getDate();
                }
                if (due != null) {
                    sum = sum.add(due);
                    if (fixed != null || person.gradeOn(c.getDate()) != person.gradeOn(asOf)
                            || !c.getDate().isAfter(asOf)) {
                        keeps = true;
                    }
                }
            }
        }
        BigDecimal total = dated.on(person.gradeOn(asOf), asOf) == null && !keeps ? null : sum;
        // the cap in force on the date of the person's latest claim that counted then (none: the date)
        BigDecimal cap = settings.capOn(latest != null ? latest : asOf);
        if (total != null && cap != null && total.compareTo(cap) > 0) {
            total = cap.setScale(2);
        }
        return new AsOf(figures, dues, counted, total);
    }

    /**
     * Each person's cut total: their cuts across every balanced pool they are a member of (as the
     * pools now show them), added up; a person with no cut is left out.
     */
    Map<Long, BigDecimal> cutTotals(String sheet) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (net.officefloor.hq.app.pool.PoolService.PoolView pool : pools.list(sheet)) {
            if (!pool.balanced()) {
                continue;
            }
            for (net.officefloor.hq.app.pool.PoolService.MemberView m : pool.members()) {
                if (m.personId() != null && !m.cut().isEmpty()) {
                    out.merge(m.personId(), new BigDecimal(m.cut()), BigDecimal::add);
                }
            }
        }
        return out;
    }

    /**
     * A sheet total: the figures added up (unknown ones skipped), leaving out the single highest and
     * the single lowest when there are three or more figures; 0.00 with none.
     */
    static BigDecimal trimmed(Collection<BigDecimal> values) {
        List<BigDecimal> known = new ArrayList<>();
        for (BigDecimal v : values) {
            if (v != null) {
                known.add(v);
            }
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (BigDecimal v : known) {
            sum = sum.add(v);
        }
        if (known.size() >= 3) {
            sum = sum.subtract(Collections.max(known)).subtract(Collections.min(known));
        }
        return sum.setScale(2);
    }

    /**
     * The status a claim had at the end of the day, as its status log records it (the last line
     * written on or before that day); null when the claim had not been added by then.
     */
    /**
     * Each person's open figure at the end of the given day: the sum of the dues of their claims that
     * belong to one of the given periods (by due-by), not left out by a retirement or a deferral on the
     * sheet's today, and OPEN or PENDING at the end of that day by their status log; by person id, in
     * the sheet's order of people, people with no such claim at 0.00.
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> openAt(String sheet, List<Period> within, LocalDate day) {
        Dues d = dues(sheet);
        LocalDate today = sheets.today(sheet);
        Map<Long, List<ClaimLogEntry>> logs = claims.logs(sheet);
        Map<Long, BigDecimal> out = new LinkedHashMap<>();
        Map<Long, Person> personOf = new HashMap<>();
        for (Person p : people.list(sheet)) {
            personOf.put(p.getId(), p);
            out.put(p.getId(), BigDecimal.ZERO.setScale(2));
        }
        for (Claim c : claims.list(sheet)) {
            BigDecimal due = d.claims().get(c.getId());
            Person owner = personOf.get(c.getPersonId());
            if (due == null || owner == null || PeriodService.of(within, c.getDueBy()) == null
                    || ClaimService.leftOutByRetirement(c, owner, today) || c.isDeferredOn(today)) {
                continue;
            }
            ClaimStatus atEnd = statusOn(logs.get(c.getId()), day);
            if (atEnd != null && atEnd.isOpen()) {
                out.merge(c.getPersonId(), due, BigDecimal::add);
            }
        }
        return out;
    }

    static ClaimStatus statusOn(List<ClaimLogEntry> log, LocalDate day) {
        ClaimStatus status = null;
        if (log != null) {
            for (ClaimLogEntry e : log) {
                if (!e.getOn().isAfter(day)) {
                    status = e.getStatus();
                }
            }
        }
        return status;
    }

    /**
     * The figure with its late charge added: for each full 30 days from the due-by to today, the
     * late percent in force on that boundary date (the due-by plus 30, 60, 90 ... days) of the
     * figure plus the charges of the boundaries before it (compounding), each rounded to two decimals in the claim's rounding mode, the charges added up; a
     * boundary whose percent is 0.00 adds nothing. Null (unknown) stays null; not yet past the
     * due-by adds nothing.
     */
    public static BigDecimal withLateCharge(BigDecimal figure, Function<LocalDate, BigDecimal> latePctOn,
            LocalDate dueBy, LocalDate today, RoundingMode mode) {
        if (figure == null || !dueBy.isBefore(today)) {
            return figure;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / 30;
        BigDecimal charge = BigDecimal.ZERO.setScale(2);
        for (long k = 1; k <= periods; k++) {
            BigDecimal pct = latePctOn.apply(dueBy.plusDays(30 * k));
            if (pct == null || pct.signum() == 0) {
                continue;
            }
            charge = charge.add(figure.add(charge).multiply(pct).divide(HUNDRED).setScale(2, mode));
        }
        return figure.add(charge);
    }

    /** The due raised to the floor; null (unknown) stays null. */
    public static BigDecimal floored(BigDecimal due, BigDecimal floor) {
        if (due == null || floor == null) {
            return due;
        }
        return due.max(floor.setScale(2));
    }

    /** amount * rate / 100, rounded to two decimals in the claim's rounding mode; null when there is no rate. */
    public static BigDecimal due(BigDecimal amount, BigDecimal rate, RoundingMode mode) {
        if (rate == null) {
            return null;
        }
        return amount.multiply(rate).divide(HUNDRED).setScale(2, mode);
    }

    /**
     * How a claim rounds: half up when the date it rounds by (its own, or for a correction the date
     * of the claim it corrects) is before the policy date in force, else half to even.
     */
    public static RoundingMode rounding(LocalDate roundsBy, LocalDate policyDate) {
        return roundsBy.isBefore(policyDate) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /**
     * How a claim rounds: by the sheet's rounding mode in force on the date it rounds by, when there
     * is one; else by the policy date as above.
     */
    public static RoundingMode rounding(DatedSettings settings, LocalDate roundsBy, LocalDate policyDate) {
        String mode = settings.roundingOn(roundsBy);
        if ("half-up".equals(mode)) {
            return RoundingMode.HALF_UP;
        }
        if ("half-even".equals(mode)) {
            return RoundingMode.HALF_EVEN;
        }
        return rounding(roundsBy, policyDate);
    }
}
