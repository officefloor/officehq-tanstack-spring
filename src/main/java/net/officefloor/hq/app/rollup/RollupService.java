package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.history.AsOfContext;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetSettingRepository;
import net.officefloor.hq.app.sheet.Settings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's figures as the screen shows them — each person's claimed and due-total, and the sheet's
 * claimed-total and due-total — and the audit of how a change moved them.
 *
 * A change takes a {@link #snapshot} before it alters anything, and calls {@link #report} once it has
 * written its own audit line(s): that records one ROLLUP line per person whose figures moved (people
 * in the order they were added, a new person counting as moved), then a TOTALS line when the sheet's
 * totals moved. A person's overdue-total (the due figures of their counted overdue claims) and the
 * sheet's (over everyone) are among the figures, so a change of today that puts a claim into or out
 * of overdue is reported too.
 */
@Service
public class RollupService {

    public static final String NA = "n/a";

    private static final Comparator<Rate> BY_FROM = Comparator.comparing(Rate::getFromDate,
            Comparator.nullsFirst(Comparator.naturalOrder()));

    /** A person's figures as shown: claimed with two decimals, due-total with two decimals or n/a. */
    public record Figures(String name, String claimed, String dueTotal, String overdueTotal) {
    }

    /** The sheet's figures at one moment: each person's (by id, in the order added) and the totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal, String overdueTotal) {
    }

    /**
     * What a late charge needs: the sheet's dated settings (the late percent and the terms in force on a
     * claim's date are the claim's), its today and its policy date in force. An OPEN (or PENDING) claim whose due-by (fixed when it was created) is before today is overdue; its due
     * gains, for every full 30 days it is overdue, the late percent in force on that boundary date of
     * its figure, each rounded to two decimals by the claim's rounding (see {@link #rounding}). The charge follows today
     * while the claim is live: a statement binds it (with the due as shown then), settling fixes it in.
     */
    public record Late(Settings settings, LocalDate today, LocalDate policy) {

        static final Late NONE = new Late(Settings.NONE, null, null);

        /** A claim's floor: the one in force on its date. */
        public BigDecimal floor(Claim c) {
            return settings.floorOn(c.getDate());
        }

        /** A claim's due-by: fixed when it was created, else its date plus the sheet's terms then. */
        public LocalDate dueBy(Claim c) {
            return c.getDueBy() != null ? c.getDueBy() : c.getDate().plusDays(settings.termsOn(c.getDate()));
        }

        /**
         * How a live figure of a claim rounding by {@code on} (its date, or for a correction the date
         * of the claim it corrects) rounds: by the sheet's rounding mode in force on that date when one is;
         * else half up when before the policy date, else half to even.
         */
        public RoundingMode rounding(LocalDate on) {
            RoundingMode mode = settings.roundingOn(on);
            if (mode != null) {
                return mode;
            }
            return policy != null && on != null && on.isBefore(policy) ? RoundingMode.HALF_UP
                    : RoundingMode.HALF_EVEN;
        }

        /**
         * The date a claim's overdue days count from: its due-by plus the grace days in force on its date
         * for {@code grade} (the grade its person had on the claim's date), else its due-by.
         */
        public LocalDate graceDueBy(Claim c, String grade) {
            LocalDate dueBy = dueBy(c);
            Integer grace = settings.gradeGraceOn(grade, c.getDate());
            return grace == null ? dueBy : dueBy.plusDays(grace);
        }

        /** Whether a claim is overdue: OPEN (or PENDING) and its due-by plus any grace is before today. */
        public boolean overdue(Claim c, String grade) {
            if (today == null || !c.getStatus().isOpen()) {
                return false;
            }
            return graceDueBy(c, grade).isBefore(today);
        }

        /**
         * The late charge on a claim whose figure (bound, else the rate figure alone) is {@code base}; none
         * while the claim is deferred.
         */
        public BigDecimal charge(Claim c, String grade, BigDecimal base) {
            // a claim deferred on today is not overdue: it gains no charge until its deferral ends
            if (!c.getStatus().isOpen() || c.isDeferredOn(today)) {
                return zero();
            }
            return chargeAsOpen(c, grade, base);
        }

        /**
         * The late charge a claim would have were it OPEN, whatever its status: for each full 30 days
         * it is overdue, the late percent in force on that boundary date (its due-by plus any grace, plus
         * 30, 60, 90 ... days) of its figure plus the charges of the boundaries before it (compounding), each rounded like the claim, added up; a boundary at 0.00 adds nothing.
         */
        public BigDecimal chargeAsOpen(Claim c, String grade, BigDecimal base) {
            // a waived claim bears no late charge, whatever its overdue state
            if (base == null || today == null || c.isCorrection() || c.isWaived()) {
                return zero();
            }
            LocalDate dueBy = graceDueBy(c, grade);
            long periods = dueBy.isBefore(today) ? ChronoUnit.DAYS.between(dueBy, today) / 30 : 0;
            BigDecimal total = zero();
            RoundingMode mode = rounding(c.getDate());
            for (long i = 1; i <= periods; i++) {
                BigDecimal pct = settings.latePctOn(dueBy.plusDays(30 * i));
                if (pct.signum() != 0) {
                    // compounding: the percent applies to the figure plus the charges before it
                    total = total.add(base.add(total).multiply(pct).divide(BigDecimal.valueOf(100), 2, mode));
                }
            }
            return total;
        }

        /** A figure with the claim's late charge added on top (none stays none). */
        public BigDecimal withCharge(Claim c, String grade, BigDecimal base) {
            return base == null ? null : base.add(charge(c, grade, base));
        }

        /**
         * A claim's live due from its rate figure: the figure raised to the floor in force on its date,
         * plus the late charge worked out on that floored figure; a correction has neither (none stays none).
         */
        public BigDecimal due(Claim c, String grade, BigDecimal base) {
            return withCharge(c, grade, floored(c, base));
        }

        /** As {@link #due}, with the late charge the claim would have were it OPEN. */
        public BigDecimal dueAsOpen(Claim c, String grade, BigDecimal base) {
            BigDecimal floored = floored(c, base);
            return floored == null ? null : floored.add(chargeAsOpen(c, grade, floored));
        }

        /** A figure raised to the claim's floor when below it; a correction has no floor. */
        public BigDecimal floored(Claim c, BigDecimal figure) {
            return figure == null || c.isCorrection() ? figure : figure.max(floor(c));
        }
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetRepository sheets;
    private final SheetSettingRepository settings;
    private final Audit audit;
    private final ClaimLogRepository claimLog;
    private final HistoryService history;
    private final ClaimShareRepository shares;
    private final PoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
            SheetRepository sheets, SheetSettingRepository settings, Audit audit, ClaimLogRepository claimLog,
            HistoryService history, ClaimShareRepository shares, PoolRepository pools,
            PoolMemberRepository poolMembers, CrewRepository crews, CrewMemberRepository crewMembers) {
        this.pools = pools;
        this.poolMembers = poolMembers;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.shares = shares;
        this.history = history;
        this.claimLog = claimLog;
        this.settings = settings;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's late charge settings as the store holds them now. */
    @Transactional(readOnly = true)
    public Late late(String sheetId) {
        Settings recorded = new Settings(settings.findBySheetIdOrderByKeyAscFromAsc(sheetId));
        return sheets.findById(sheetId)
                .map(s -> new Late(recorded, s.getToday(), s.effectivePolicyDate()))
                .orElse(Late.NONE);
    }

    /**
     * A person's cap: the one in force on the date of their latest claim that counts (none counting: on
     * the sheet's today); none: no cap.
     */
    public static BigDecimal personCap(Settings settings, List<Claim> counted, LocalDate today) {
        LocalDate latest = counted.stream().map(Claim::getDate).filter(Objects::nonNull)
                .max(java.util.Comparator.naturalOrder()).orElse(today);
        return settings.capOn(latest);
    }

    /** A due-total held to the cap: at most the cap when there is one; n/a (none) is not capped. */
    public static BigDecimal capped(BigDecimal cap, BigDecimal due) {
        return capped(cap, null, due);
    }

    /**
     * A due-total held to the cap less the person's cut total (not below 0.00): the cap covers their
     * due-total plus their cut total. No cap: not capped; n/a (none) is not capped.
     */
    public static BigDecimal capped(BigDecimal cap, BigDecimal cut, BigDecimal due) {
        if (due == null || cap == null) {
            return due;
        }
        BigDecimal limit = cut == null ? cap : cap.subtract(cut).max(BigDecimal.ZERO);
        return due.compareTo(limit) <= 0 ? due : limit.setScale(2);
    }

    /**
     * Each person's cut total as the pools show it now, by person id: their cuts across every pool
     * (and crew) they are a member of, added up (a person with no cut left out).
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Optional<Sheet> sheet = sheets.findById(sheetId);
        if (sheet.isEmpty()) {
            return Map.of();
        }
        Settings recorded = new Settings(settings.findBySheetIdOrderByKeyAscFromAsc(sheetId));
        PoolService.Rows rows = new PoolService.Rows(people.findBySheetIdOrderByPositionAscIdAsc(sheetId),
                pools.findBySheetIdOrderByIdAsc(sheetId), poolMembers.findBySheetIdOrderByIdAsc(sheetId),
                crews.findBySheetIdOrderByIdAsc(sheetId), crewMembers.findBySheetIdOrderByIdAsc(sheetId),
                recorded.pot(), sheet.get().getToday());
        Map<Long, BigDecimal> cuts = new LinkedHashMap<>();
        for (PoolService.PoolState s : PoolService.list(rows)) {
            for (PoolService.Member m : s.members()) {
                if (m.person() != null && m.cut() != null) {
                    cuts.merge(m.person().getId(), m.cut(), BigDecimal::add);
                }
            }
        }
        return cuts;
    }

    /** The sheet's figures as the store holds them now. */
    @Transactional(readOnly = true)
    public Snapshot snapshot(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        List<Rate> sheetRates = chainRates(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Late late = late(sheetId);
        Map<Long, BigDecimal> cuts = late.settings().recorded().containsKey(Settings.CAP) ? cutTotals(sheetId) : Map.of();
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = zero();
        List<BigDecimal> dues = new ArrayList<>();
        List<BigDecimal> overdues = new ArrayList<>();
        List<Person> sheetPeople = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, List<ClaimShare>> shared = sharesOf(sheetId);
        Map<Long, List<BigDecimal>> held = heldParts(sheetPeople, sheetClaims, shared, sheetRates, late, today);
        Map<Long, Person> byId = byId(sheetPeople);
        for (Person p : sheetPeople) {
            List<Claim> counted = sheetClaims.stream()
                    .filter(c -> c.getPersonId().equals(p.getId()) && counts(p, c, today)).toList();
            List<BigDecimal> parts = held.getOrDefault(p.getId(), List.of());
            BigDecimal claimed = sheetClaims.stream()
                    .filter(c -> c.getPersonId().equals(p.getId()) && countsClaimed(p, c, today) && !corrects(c))
                    .map(Claim::getAmount).reduce(zero(), BigDecimal::add)
                    .setScale(2, RoundingMode.UNNECESSARY);
            boolean noRateToday = today == null || inForce(sheetRates, p.gradeOn(today), today).isEmpty();
            boolean anyFigure = counted.stream().anyMatch(c -> keepsFigure(sheetRates, late, p, c, today, sheetClaims));
            BigDecimal due = noRateToday && !anyFigure && parts.isEmpty() ? null
                    : counted.stream().map(c -> ownFigure(figure(sheetRates, late, p, c, sheetClaims), c,
                            shared.get(c.getId()), byId, sheetRates, late, sheetClaims))
                            .filter(Objects::nonNull).reduce(zero(), BigDecimal::add)
                            .add(parts.stream().reduce(zero(), BigDecimal::add)).setScale(2, RoundingMode.UNNECESSARY);
            due = capped(personCap(late.settings(), counted, today), cuts.get(p.getId()), due);
            BigDecimal overdue = counted.stream().filter(c -> late.overdue(c, p.gradeOn(c.getDate())))
                    .map(c -> figure(sheetRates, late, p, c, sheetClaims)).filter(Objects::nonNull)
                    .reduce(zero(), BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
            overdues.add(overdue);
            claimedTotal = claimedTotal.add(claimed);
            if (due != null) {
                dues.add(due);
            }
            figures.put(p.getId(), new Figures(p.getName(), claimed.toPlainString(),
                    due == null ? NA : due.toPlainString(), overdue.toPlainString()));
        }
        return new Snapshot(figures, claimedTotal.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                trimmedSum(dues).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                trimmedSum(overdues).setScale(2, RoundingMode.UNNECESSARY).toPlainString());
    }

    /** Every claim's shares on the sheet, each claim's in the order added, by claim id. */
    private Map<Long, List<ClaimShare>> sharesOf(String sheetId) {
        Map<Long, List<ClaimShare>> byClaim = new LinkedHashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        return byClaim;
    }

    /**
     * The parts each holder takes of the shared claims that count for their own person, by holder id
     * (see {@link #part}; a part at a grade with no rate is left out).
     */
    private static Map<Long, List<BigDecimal>> heldParts(List<Person> sheetPeople, List<Claim> sheetClaims,
            Map<Long, List<ClaimShare>> shared, List<Rate> sheetRates, Late late, LocalDate today) {
        Map<Long, List<BigDecimal>> held = new LinkedHashMap<>();
        if (shared.isEmpty()) {
            return held;
        }
        Map<Long, Person> byId = byId(sheetPeople);
        for (Claim c : sheetClaims) {
            List<ClaimShare> of = shared.get(c.getId());
            Person owner = byId.get(c.getPersonId());
            if (of == null || owner == null || !counts(owner, c, today)) {
                continue;
            }
            BigDecimal due = figure(sheetRates, late, owner, c, sheetClaims);
            for (ClaimShare s : of) {
                BigDecimal part = part(s, c, due, byId.get(s.getPersonId()), sheetRates, late, sheetClaims);
                if (part != null) {
                    held.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(part);
                }
            }
        }
        return held;
    }

    private static Map<Long, Person> byId(List<Person> sheetPeople) {
        Map<Long, Person> byId = new LinkedHashMap<>();
        sheetPeople.forEach(p -> byId.put(p.getId(), p));
        return byId;
    }

    /**
     * A holder's part of a shared claim. A settled claim keeps its parts as frozen: its settled due
     * times the share divided by 100, rounded half to even. Otherwise the claim's amount times the
     * share divided by 100, times the rate of the holder's own grade in force on the claim's date
     * divided by 100, rounded like the claim (none when the holder's grade has no rate).
     */
    private static BigDecimal part(ClaimShare s, Claim c, BigDecimal due, Person holder, List<Rate> sheetRates,
            Late late, List<Claim> sheetClaims) {
        if (c.getSettledDue() != null) {
            return s.partOf(due);
        }
        if (holder == null) {
            return null;
        }
        return inForce(sheetRates, holder.gradeOn(c.getDate()), c)
                .map(r -> c.getAmount().multiply(s.getPct()).multiply(r.getPct())
                        .divide(BigDecimal.valueOf(10000), 2, late.rounding(roundOn(c, sheetClaims))))
                .orElse(null);
    }

    /**
     * What a claim's own person keeps of its due figure: the figure less the holders' parts (a part at a
     * grade with no rate takes 0.00; none stays none).
     */
    private static BigDecimal ownFigure(BigDecimal due, Claim c, List<ClaimShare> of, Map<Long, Person> byId,
            List<Rate> sheetRates, Late late, List<Claim> sheetClaims) {
        if (due == null || of == null) {
            return due;
        }
        BigDecimal own = due;
        for (ClaimShare s : of) {
            BigDecimal part = part(s, c, due, byId.get(s.getPersonId()), sheetRates, late, sheetClaims);
            if (part != null) {
                own = own.subtract(part);
            }
        }
        return own;
    }

    /** A person's score as the screen shows it: name and whole-number score. */
    public record Score(String name, String score) {
    }

    /**
     * Each person's score as the store holds the sheet now, by id in list order: their settled figures
     * (the due of their counted SETTLED claims that correct nothing; 0.00 while their due-total is n/a) divided by 100, less
     * 5 for every counted overdue claim, rounded half to even to a whole number.
     */
    @Transactional(readOnly = true)
    public Map<Long, Score> scores(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        List<Rate> sheetRates = chainRates(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Late late = late(sheetId);
        Map<Long, Score> scores = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            List<Claim> counted = sheetClaims.stream()
                    .filter(c -> c.getPersonId().equals(p.getId()) && counts(p, c, today)).toList();
            boolean noRateToday = today == null || inForce(sheetRates, p.gradeOn(today), today).isEmpty();
            boolean anyFigure = counted.stream().anyMatch(c -> keepsFigure(sheetRates, late, p, c, today, sheetClaims));
            BigDecimal settled = noRateToday && !anyFigure ? zero()
                    : counted.stream().filter(c -> c.getStatus() == ClaimStatus.SETTLED && !corrects(c))
                            .map(c -> figure(sheetRates, late, p, c, sheetClaims)).filter(Objects::nonNull)
                            .reduce(zero(), BigDecimal::add);
            long overdue = counted.stream().filter(c -> late.overdue(c, p.gradeOn(c.getDate()))).count();
            BigDecimal score = settled.divide(BigDecimal.valueOf(100))
                    .subtract(BigDecimal.valueOf(5 * overdue)).setScale(0, RoundingMode.HALF_EVEN);
            scores.put(p.getId(), new Score(p.getName(), score.toPlainString()));
        }
        return scores;
    }

    /** Whether a claim corrects another (a correction is left out of claimed, not out of due). */
    static boolean corrects(Claim c) {
        return c.isCorrection() || (c.getCorrects() != null && !c.getCorrects().isBlank());
    }

    /**
     * A sheet total of people's figures: their sum, leaving out the single highest and the single
     * lowest figure when there are three or more.
     */
    public static BigDecimal trimmedSum(List<BigDecimal> figures) {
        BigDecimal sum = figures.stream().reduce(zero(), BigDecimal::add);
        if (figures.size() >= 3) {
            BigDecimal max = figures.stream().max(Comparator.naturalOrder()).orElseThrow();
            BigDecimal min = figures.stream().min(Comparator.naturalOrder()).orElseThrow();
            sum = sum.subtract(max).subtract(min);
        }
        return sum;
    }

    /** The due figure a claim of a person shows now, as the store holds the sheet now (none: n/a). */
    @Transactional(readOnly = true)
    public BigDecimal dueShown(String sheetId, Person p, Claim c) {
        List<Rate> sheetRates = chainRates(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        return figure(sheetRates, late(sheetId), p, c, sheetClaims);
    }

    /**
     * The figure a claim would have now as an OPEN claim bound by no statement: the rate in force on
     * its date for the grade its person had then with its late charge on top as of the sheet's today,
     * at least the floor (none: n/a when no rate applies).
     */
    @Transactional(readOnly = true)
    public BigDecimal dueAsOpenUnbound(String sheetId, Person p, Claim c) {
        List<Rate> sheetRates = chainRates(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Late late = late(sheetId);
        BigDecimal base = inForce(sheetRates, p.gradeOn(c.getDate()), c)
                .map(r -> applyRate(c.getAmount(), r.getPct(), late.rounding(roundOn(c, sheetClaims))))
                .orElse(null);
        return late.dueAsOpen(c, p.gradeOn(c.getDate()), base);
    }

    /**
     * What a statement of a person takes, as of {@code late}'s today (which stands in for the sheet's
     * today throughout): the person's claims that count then (newest first), the figure each is bound
     * to (its due as shown then: settled, else the one it is already bound to, else its rate figure with
     * its late charge on top, at least its floor), and the person's due-total then (n/a: none).
     */
    public record Stated(List<Claim> counted, List<BigDecimal> figures, BigDecimal dueTotal) {
    }

    /** A statement of a person as the store holds the sheet now, as of its today. */
    @Transactional(readOnly = true)
    public Stated stated(String sheetId, Person p) {
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        List<Rate> sheetRates = chainRates(sheetId);
        Late late = late(sheetId);
        Map<Long, List<ClaimShare>> shared = sharesOf(sheetId);
        List<Person> sheetPeople = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        List<BigDecimal> parts = heldParts(sheetPeople, sheetClaims, shared,
                sheetRates, late, late.today()).getOrDefault(p.getId(), List.of());
        return stated(p, sheetClaims, sheetRates, late, cutTotals(sheetId).get(p.getId()), shared, parts,
                byId(sheetPeople));
    }

    /**
     * A statement of a person from the sheet's claims, rates and settings as given (live, or as they
     * stood at the end of a past date), as of {@code late}'s today.
     */
    public static Stated stated(Person p, List<Claim> sheetClaims, List<Rate> sheetRates, Late late) {
        return stated(p, sheetClaims, sheetRates, late, null);
    }

    /** As above, the due-total held to the cap less the person's cut total (none: no cut). */
    public static Stated stated(Person p, List<Claim> sheetClaims, List<Rate> sheetRates, Late late, BigDecimal cut) {
        return stated(p, sheetClaims, sheetRates, late, cut, Map.of(), List.of(), Map.of());
    }

    /**
     * As above, with the claims' shares: the due-total takes what the person keeps of each of their own
     * figures (less the holders' parts) plus the parts they hold of others' shared claims, as the
     * person's due-total shows it.
     */
    private static Stated stated(Person p, List<Claim> sheetClaims, List<Rate> sheetRates, Late late, BigDecimal cut,
            Map<Long, List<ClaimShare>> shared, List<BigDecimal> parts, Map<Long, Person> byId) {
        LocalDate today = late.today();
        List<Claim> counted = sheetClaims.stream()
                .filter(c -> c.getPersonId().equals(p.getId()) && counts(p, c, today)).toList();
        // the figure each is bound to is its due as shown then: settled, else the one it is bound to
        // (kept as it is), else its rate figure with its late charge on top, at least its floor
        List<BigDecimal> figures = new ArrayList<>();
        for (Claim c : counted) {
            figures.add(figure(sheetRates, late, p, c, sheetClaims));
        }
        List<BigDecimal> shown = figures;
        // n/a when the grade has no rate today and no counted claim keeps a fixed figure, a figure at a
        // grade the person had on the claim's date other than today's, or a figure dated up to today
        boolean noRateToday = today == null || inForce(sheetRates, p.gradeOn(today), today).isEmpty();
        String gradeToday = p.gradeOn(today);
        boolean anyFixed = false;
        for (int i = 0; i < counted.size(); i++) {
            Claim c = counted.get(i);
            anyFixed |= fixed(c) != null || ((!Objects.equals(p.gradeOn(c.getDate()), gradeToday)
                    || !c.getDate().isAfter(today)) && figures.get(i) != null);
        }
        BigDecimal kept = zero();
        for (int i = 0; i < counted.size(); i++) {
            Claim c = counted.get(i);
            BigDecimal own = ownFigure(shown.get(i), c, shared.get(c.getId()), byId, sheetRates, late, sheetClaims);
            if (own != null) {
                kept = kept.add(own);
            }
        }
        BigDecimal dueTotal = noRateToday && !anyFixed && parts.isEmpty() ? null
                : kept.add(parts.stream().reduce(zero(), BigDecimal::add));
        dueTotal = capped(personCap(late.settings(), counted, today), cut, dueTotal);
        return new Stated(counted, figures, dueTotal);
    }

    /**
     * Each person's due-total for a period (from..to, inclusive) as the screen shows it now, by person
     * id in the order added: the due figures, as shown now, of their claims whose due-by falls in it that counted by
     * the status each had at the end of the period's last day (as its status log records it: a claim
     * added after then does not count), less a claim deferred or held as the live rules say; added up
     * the same way as the sheet's due-total (0.00 for a person whose due-total is n/a; a claim whose
     * due is n/a adds nothing). The period's due-total is their sum.
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> personPeriodDueTotals(String sheetId, LocalDate from, LocalDate to) {
        return personPeriodFigures(sheetId, to,
                (c, status) -> !c.getPeriodDate().isBefore(from) && !c.getPeriodDate().isAfter(to));
    }

    /**
     * Each person's carried figure for a period ending on {@code to}, by person id in the order added:
     * the due figures, as shown now, of their claims that count by the status at the end of that day,
     * whose due-by falls in one of the {@code earlier} periods (each a from..to pair), and that were
     * still OPEN or PENDING then (0.00 for a person whose due-total is n/a, or when nothing is carried).
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> personPeriodCarried(String sheetId, LocalDate to, List<LocalDate[]> earlier) {
        return personPeriodFigures(sheetId, to, (c, status) -> status.isOpen() && earlier.stream()
                .anyMatch(q -> !c.getPeriodDate().isBefore(q[0]) && !c.getPeriodDate().isAfter(q[1])));
    }

    private Map<Long, BigDecimal> personPeriodFigures(String sheetId, LocalDate to,
            java.util.function.BiPredicate<Claim, ClaimStatus> pick) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        List<Rate> sheetRates = chainRates(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = new LinkedHashMap<>();
        for (ClaimLogEntry e : claimLog.findBySheetIdOrderByIdAsc(sheetId)) {
            logs.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        Late late = late(sheetId);
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal total = zero();
            List<Claim> counted = sheetClaims.stream()
                    .filter(c -> c.getPersonId().equals(p.getId())
                            && countedAt(p, c, statusAt(c, logs.get(c.getId()), to), today))
                    .toList();
            boolean noRateToday = today == null || inForce(sheetRates, p.gradeOn(today), today).isEmpty();
            if (!noRateToday || counted.stream().anyMatch(c -> keepsFigure(sheetRates, late, p, c, today, sheetClaims))) {
                for (Claim c : counted) {
                    if (pick.test(c, statusAt(c, logs.get(c.getId()), to))) {
                        BigDecimal due = figure(sheetRates, late, p, c, sheetClaims);
                        if (due != null) {
                            total = total.add(due);
                        }
                    }
                }
            }
            totals.put(p.getId(), total.setScale(2, RoundingMode.UNNECESSARY));
        }
        return totals;
    }

    /** A claim's status at the end of a day by its log; a claim with no log is taken as it is now. */
    private static ClaimStatus statusAt(Claim c, List<ClaimLogEntry> log, LocalDate day) {
        return log == null || log.isEmpty() ? c.getStatus() : ClaimLogEntry.statusAsOf(log, day);
    }

    /**
     * Whether a claim that had {@code status} counts: the status counts, it is not an open claim
     * (then) unbound of a person whose retirement date is reached — as the live rules say, so only while
     * it is still open now —, and it is not deferred on today.
     */
    private static boolean countedAt(Person p, Claim c, ClaimStatus status, LocalDate today) {
        return status != null && status.counts()
                && !(status.isOpen() && c.getStatus().isOpen() && !c.isBound() && leftOut(p, c, today))
                && !c.isDeferredOn(today);
    }

    /**
     * Record how the figures moved since {@code before}: a ROLLUP line per person whose figures
     * changed (or who is new), then TOTALS when the sheet's totals changed. Nothing when none moved.
     */
    @Transactional(readOnly = true)
    public void report(String sheetId, String by, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before.people().get(e.getKey());
            if (was == null || !was.claimed().equals(now.claimed()) || !was.dueTotal().equals(now.dueTotal())
                    || !was.overdueTotal().equals(now.overdueTotal())) {
                audit.change("ROLLUP", sheetId, by, "person", now.name(), "claimed", now.claimed(),
                        "due-total", now.dueTotal(), "overdue-total", now.overdueTotal());
            }
        }
        if (!before.claimedTotal().equals(after.claimedTotal()) || !before.dueTotal().equals(after.dueTotal())
                || !before.overdueTotal().equals(after.overdueTotal())) {
            audit.change("TOTALS", sheetId, by, "claimed-total", after.claimedTotal(), "due-total",
                    after.dueTotal(), "overdue-total", after.overdueTotal());
        }
        alerts(sheetId, by, before, after);
    }

    /**
     * Record an ALERT line, in list order, for each person whose due-total went from at or below the
     * sheet's alert threshold (or none, or no due-total) to above it between {@code before} and
     * {@code after}; a person already above it alerts again only once they have been back at or below
     * it. Nothing while the sheet has no alert threshold.
     */
    @Transactional(readOnly = true)
    public void alerts(String sheetId, String by, Snapshot before, Snapshot after) {
        BigDecimal threshold = new Settings(settings.findBySheetIdOrderByKeyAscFromAsc(sheetId)).alertThreshold();
        if (threshold == null) {
            return;
        }
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before == null ? null : before.people().get(e.getKey());
            if (above(now.dueTotal(), threshold) && (was == null || !above(was.dueTotal(), threshold))) {
                audit.change("ALERT", sheetId, by, "name", now.name(), "due-total", now.dueTotal());
            }
        }
    }

    /** Whether a shown due-total is above a threshold (n/a never is). */
    private static boolean above(String dueTotal, BigDecimal threshold) {
        return !NA.equals(dueTotal) && new BigDecimal(dueTotal).compareTo(threshold) > 0;
    }

    /**
     * Whether a person's claim counts toward live totals: OPEN and SETTLED claims do, except a
     * person's OPEN (and PENDING) claims once their retirement date is reached on {@code today},
     * unless bound by a statement, and a claim deferred on the sheet's {@code today}. A hold takes no claim out.
     */
    public static boolean counts(Person p, Claim c, LocalDate today) {
        return c.getStatus().counts() && !(c.getStatus().isOpen() && !c.isBound() && leftOut(p, c, today))
                && !c.isDeferredOn(today);
    }

    /**
     * Whether a person's claim counts toward claimed: as {@link #counts}, except that a hold (the
     * person's or the claim's own) does not take it out — a held claim's amount is claimed, only its due
     * leaves the totals. Retirement still leaves an open, unbound claim out.
     */
    public static boolean countsClaimed(Person p, Claim c, LocalDate today) {
        return c.getStatus().counts() && !(c.getStatus().isOpen() && !c.isBound() && p.retiredOn(today))
                && !c.isDeferredOn(today);
    }

    /**
     * Whether a person's open, unbound claim is left out of the live totals: their retirement date is
     * reached on the sheet's {@code today}. A hold (the person's or the claim's own) leaves no claim out of
     * any total; it only takes the person's cut out of the pools.
     */
    private static boolean leftOut(Person p, Claim c, LocalDate today) {
        return p.retiredOn(today);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    /** The figure a claim keeps whatever rates do: settled, else bound by a statement; none if live. */
    private static BigDecimal fixed(Claim c) {
        return c.getSettledDue() != null ? c.getSettledDue() : c.isBound() ? c.getStatedDue() : null;
    }

    /**
     * Whether a claim gives its person a due-total even when the grade in force on the sheet's today
     * has no rate today: a figure it keeps whatever rates do, a figure at a grade the person had on
     * its date other than today's, or a figure on a date up to today (a rate that ended before today).
     */
    private static boolean keepsFigure(List<Rate> sheetRates, Late late, Person p, Claim c,
            LocalDate today, List<Claim> sheetClaims) {
        if (fixed(c) != null) {
            return true;
        }
        return today != null && (!Objects.equals(p.gradeOn(c.getDate()), p.gradeOn(today))
                        || !c.getDate().isAfter(today))
                && figure(sheetRates, late, p, c, sheetClaims) != null;
    }

    /**
     * The due figure a claim shows now (none: n/a): settled, else its bound or live rate figure with its
     * late charge on top, at least the floor in force on its date.
     */
    private static BigDecimal figure(List<Rate> sheetRates, Late late, Person p, Claim c,
            List<Claim> sheetClaims) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isBound()) {
            // a statement binds the due as shown then, its late charge and floor included
            return c.getStatedDue();
        }
        return late.due(c, p.gradeOn(c.getDate()), inForce(sheetRates, p.gradeOn(c.getDate()), c)
                .map(r -> applyRate(c.getAmount(), r.getPct(), late.rounding(roundOn(c, sheetClaims))))
                .orElse(null));
    }

    /**
     * An amount's live due at a rate: the amount times the percent, divided by 100 and rounded to two
     * decimals the given way (by size: a half rounds away from zero when rounding half up) — the rate
     * figure alone; the floor is applied last, after the late charge (see {@link Late#due}).
     */
    public static BigDecimal applyRate(BigDecimal amount, BigDecimal pct, RoundingMode rounding) {
        return amount.multiply(pct).divide(BigDecimal.valueOf(100), 2, rounding);
    }

    /**
     * The date a claim's live figures round by: its own date, except a correction rounds by the date of
     * the claim it corrects (the same person's claim with that number), when there is one.
     */
    public static LocalDate roundOn(Claim c, List<Claim> sheetClaims) {
        if (c.isCorrection() && c.getCorrects() != null) {
            for (Claim o : sheetClaims) {
                if (o.getPersonId().equals(c.getPersonId()) && c.getCorrects().equals(o.getNumber())) {
                    return o.getDate();
                }
            }
        }
        return c.getDate();
    }

    /** The date a claim's live figures round by, as the store holds the sheet's claims now. */
    @Transactional(readOnly = true)
    public LocalDate roundOn(String sheetId, Claim c) {
        if (c.isCorrection() && c.getCorrects() != null) {
            return claims.findBySheetIdAndPersonIdAndNumber(sheetId, c.getPersonId(), c.getCorrects())
                    .map(Claim::getDate).orElse(c.getDate());
        }
        return c.getDate();
    }

    /** How many sheets up the parent chain a grade's rate is looked for when the sheet has none in force. */
    public static final int PARENT_LEVELS = 3;

    /**
     * The sheet's own rates (level 0) followed by those of its parent (level 1), the parent's parent
     * (level 2) and the one above that (level 3), then — for a clone — those of the sheet it was cloned
     * from and so on up that sheet's parents and source (each a level further), as the store holds them
     * now; the chain skips a sheet already in it.
     */
    @Transactional(readOnly = true)
    public List<Rate> chainRates(String sheetId) {
        List<Rate> all = new ArrayList<>(rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId));
        all.addAll(ancestorRates(sheetId));
        return all;
    }

    /**
     * The rates of the sheet's ancestors only (levels 1 to 3), as the store holds them now — or, while
     * the request is an as-of view, as each ancestor stood at the end of that date.
     */
    @Transactional(readOnly = true)
    public List<Rate> ancestorRates(String sheetId) {
        return ancestorRates(sheetId, AsOfContext.current().orElse(null));
    }

    /**
     * The rates of the sheet's ancestors only (levels 1 to 3): each ancestor's as they stood at the end
     * of {@code asOf} (its live rates while its today has not passed it; none when it had none then),
     * or as the store holds them now when {@code asOf} is none. The chain is the one the sheets name now.
     */
    @Transactional(readOnly = true)
    public List<Rate> ancestorRates(String sheetId, LocalDate asOf) {
        List<Rate> all = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>(List.of(sheetId));
        int level = 0;
        String at = sheetId;
        while (at != null) {
            // up to three sheets up this sheet's parent chain
            String up = at;
            for (int step = 1; step <= PARENT_LEVELS; step++) {
                String parent = parentOf(up);
                if (parent == null || !seen.add(parent)) {
                    break;
                }
                level++;
                for (Rate r : ratesOf(parent, asOf)) {
                    all.add(r.inherited(level));
                }
                up = parent;
            }
            // then the sheet it was cloned from (and so on up that sheet's parents and source)
            String source = sourceOf(at);
            if (source == null || !seen.add(source)) {
                break;
            }
            level++;
            for (Rate r : ratesOf(source, asOf)) {
                all.add(r.inherited(level));
            }
            at = source;
        }
        return all;
    }

    /** The sheet a sheet was cloned from, as the store holds it now; none when it is not a clone. */
    @Transactional(readOnly = true)
    public String sourceOf(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getClonedFrom).orElse(null);
    }

    /** A sheet's own rates now, or as they stood at the end of a date its today has passed. */
    private List<Rate> ratesOf(String sheetId, LocalDate asOf) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        if (asOf == null || today == null || !today.isAfter(asOf)) {
            return rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId);
        }
        return history.asOf(sheetId, asOf).map(HistoryService.State::rates).orElse(List.of());
    }

    /** A sheet's parent sheet id as the store holds it now; none when it names none. */
    @Transactional(readOnly = true)
    public String parentOf(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getParent).orElse(null);
    }

    /**
     * A grade's rate in force on a date from a chain of rates (see {@link #chainRates}): the sheet's own
     * in force then, else its parent's, and so on up the chain; none when no level has one.
     */
    public static Optional<Rate> inForce(List<Rate> sheetRates, String grade, LocalDate on) {
        return inForce(sheetRates, grade, on, null, false);
    }

    /**
     * The grade's rate that applies to a claim (on its date): as {@link #inForce(List, String, LocalDate)},
     * but a forward-only rate saved after the claim was added does not apply to it (it keeps the value
     * that applied to it before, else an earlier-starting rate does).
     */
    public static Optional<Rate> inForce(List<Rate> sheetRates, String grade, Claim c) {
        return inForce(sheetRates, grade, c.getDate(), c.getAddedSeq(), true);
    }

    /** As {@link #inForce(List, String, Claim)}, for a claim added at {@code addedSeq} dated {@code on}. */
    public static Optional<Rate> inForce(List<Rate> sheetRates, String grade, LocalDate on, Long addedSeq) {
        return inForce(sheetRates, grade, on, addedSeq, true);
    }

    private static Optional<Rate> inForce(List<Rate> sheetRates, String grade, LocalDate on, Long addedSeq,
            boolean forClaim) {
        int top = sheetRates.stream().mapToInt(Rate::getLevel).max().orElse(0);
        for (int level = 0; level <= top; level++) {
            Optional<Rate> found = inForceAt(sheetRates, grade, on, level, addedSeq, forClaim);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private static Optional<Rate> inForceAt(List<Rate> sheetRates, String grade, LocalDate on, int level,
            Long addedSeq, boolean forClaim) {
        List<Rate> mine = new ArrayList<>();
        for (Rate r : sheetRates) {
            if (r.getLevel() == level && r.getGrade().equals(grade) && r.appliesOn(on)) {
                if (forClaim) {
                    r.seenBy(addedSeq).ifPresent(mine::add);
                } else {
                    mine.add(r);
                }
            }
        }
        // the latest-starting rate is the one that would apply; past its to-date, none does
        return mine.stream().max(BY_FROM).filter(r -> r.runsThrough(on));
    }
}
