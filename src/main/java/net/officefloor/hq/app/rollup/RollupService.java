package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.pool.PoolService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The sheet's figures — each person's claimed, due-total and overdue-total, and the sheet's
 * claimed-total, due-total and overdue-total — as the screen shows them. A change takes a {@link Snapshot} before it alters anything
 * and calls {@link #audit} after its own audit lines: one ROLLUP line per person whose figures moved
 * (in list order; a new person counts as moved), then a TOTALS line when the sheet's
 * totals moved. The sheet's due-total and overdue-total leave out the single highest and the single
 * lowest person's figure when three or more people have one (an n/a due-total is no figure).
 * With an alert threshold set, an ALERT line follows for each person (in list order) whose due-total
 * went from at or below it (or none) to above it.
 */
@Service
public class RollupService {

    /** Shown for a due-total whose grade has no rate. */
    public static final String NA = "n/a";

    /** A person's figures. */
    public record Figures(String name, String claimed, String dueTotal, String overdueTotal) {
    }

    /** The sheet's figures at one moment: each person's (by person id, in the order added) and the totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal,
            String overdueTotal) {
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateChain rateChain;
    private final SheetRepository sheets;
    private final Audit audit;
    private final ClaimLogRepository log;
    private final ClaimShareRepository shares;
    private final ObjectProvider<PoolService> pools;

    public RollupService(PersonRepository people, ClaimRepository claims, RateChain rateChain,
            SheetRepository sheets, Audit audit, ClaimLogRepository log, ClaimShareRepository shares,
            ObjectProvider<PoolService> pools) {
        this.pools = pools;
        this.shares = shares;
        this.log = log;
        this.people = people;
        this.claims = claims;
        this.rateChain = rateChain;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's figures as the store (and this transaction) holds them now. */
    public Snapshot snapshot(String sheetId) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        LocalDate today = sheet == null ? null : sheet.getToday();
        List<Rate> sheetRates = rateChain.of(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        long claimedTotal = 0;
        List<Long> dueFigures = new java.util.ArrayList<>();
        List<Long> overdueFigures = new java.util.ArrayList<>();
        List<Person> listed = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        Map<Long, List<ClaimShare>> sharesOf = new java.util.HashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            sharesOf.computeIfAbsent(s.getClaimId(), k -> new java.util.ArrayList<>()).add(s);
        }
        // Each person's claimed, due and overdue (cents) and whether a figure is kept, by person id.
        Map<Long, long[]> acc = new LinkedHashMap<>();
        // The date of each person's latest counting claim: the cap in force on it holds their due-total.
        Map<Long, LocalDate> latest = new java.util.HashMap<>();
        Map<Long, Person> byId = new java.util.HashMap<>();
        for (Person p : listed) {
            acc.put(p.getId(), new long[4]);
            byId.put(p.getId(), p);
        }
        for (Person p : listed) {
            long[] mine = acc.get(p.getId());
            for (Claim c : sheetClaims) {
                if (!c.getPersonId().equals(p.getId())) {
                    continue;
                }
                if (!c.isCorrection() && p.countsClaimed(c, today)) {
                    // claimed leaves out the claims that correct another; a hold does not take a claim out
                    mine[0] += cents(c.getAmount());
                }
                if (!p.counts(c, today)) {
                    continue;
                }
                latest.merge(p.getId(), c.getDate(), (a, b) -> a.isAfter(b) ? a : b);
                BigDecimal figure = charged(sheet, figure(sheet, sheetClaims, sheetRates, p, c), c, p.gradeOn(c.getDate()));
                if (figure == null) {
                    continue;
                }
                long whole = cents(figure);
                long rest = whole;
                // each holder of a share takes their part; the claim's own person the rest
                for (ClaimShare s : sharesOf.getOrDefault(c.getId(), List.of())) {
                    long[] theirs = acc.get(s.getPersonId());
                    if (theirs == null) {
                        continue;
                    }
                    long part = holderPart(sheet, sheetClaims, sheetRates, c, s, byId.get(s.getPersonId()), whole);
                    rest -= part;
                    theirs[1] += part;
                    if (pricedFor(sheetRates, c, byId.get(s.getPersonId()))) {
                        theirs[3] = 1; // a part at no rate (0.00) is no figure the holder keeps
                    }
                }
                mine[1] += rest;
                if (isOverdue(c, today, sheet == null ? c.getDueBy() : sheet.lateFrom(c.getDueBy(), p.gradeOn(c.getDate()), c.getDate()))) {
                    mine[2] += whole;
                }
                if ((c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null) || (c.isStated() && c.getStatus().isBound())
                        || !Objects.equals(p.gradeOn(c.getDate()), p.gradeOn(today))
                        // priced at a rate that was in force on its date, though none is today (it has ended)
                        || (today != null && !c.getDate().isAfter(today))) {
                    mine[3] = 1;
                }
            }
        }
        // the cap covers a person's due-total plus their cut total
        Map<Long, Long> cuts = sheet == null || !sheet.hasAnyCap() ? Map.of() : pools.getObject().personCutCents(sheet);
        for (Person p : listed) {
            long[] mine = acc.get(p.getId());
            long claimed = mine[0];
            long due = mine[1];
            long overdue = mine[2];
            boolean kept = mine[3] != 0;
            boolean rateToday = today != null && Rate.inForce(sheetRates, p.gradeOn(today), today).isPresent();
            if (sheet != null) {
                due = sheet.capped(due, cuts.getOrDefault(p.getId(), 0L), latest.get(p.getId()));
            }
            String personDue = !rateToday && !kept ? NA : format(due);
            claimedTotal += claimed;
            overdueFigures.add(overdue);
            if (!NA.equals(personDue)) {
                dueFigures.add(due);
            }
            figures.put(p.getId(), new Figures(p.getName(), format(claimed), personDue, format(overdue)));
        }
        return new Snapshot(figures, format(claimedTotal), format(trimmedSum(dueFigures)),
                format(trimmedSum(overdueFigures)));
    }

    /**
     * Each person's score (by person id, in list order) as the screen shows it, by the sheet's today:
     * the due of their counting SETTLED claims that correct nothing (in cents) / 100 points, minus 5 per counting overdue
     * claim, rounded half to even to a whole number.
     */
    public Map<Long, Score> scores(String sheetId) {
        Map<Long, Score> scores = new LinkedHashMap<>();
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        if (sheet == null) {
            return scores;
        }
        LocalDate today = sheet.getToday();
        List<Rate> sheetRates = rateChain.of(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            long settled = 0;
            long overdue = 0;
            for (Claim c : sheetClaims) {
                if (!c.getPersonId().equals(p.getId()) || !p.counts(c, today)) {
                    continue;
                }
                if (isOverdue(c, today, sheet.lateFrom(c.getDueBy(), p.gradeOn(c.getDate()), c.getDate()))) {
                    overdue++;
                }
                if (c.getStatus() == ClaimStatus.SETTLED && !c.isCorrection()) {
                    BigDecimal figure = charged(sheet, figure(sheet, sheetClaims, sheetRates, p, c), c,
                            p.gradeOn(c.getDate()));
                    if (figure != null) {
                        settled += cents(figure);
                    }
                }
            }
            long score = BigDecimal.valueOf(settled - 50000 * overdue)
                    .divide(BigDecimal.valueOf(10000), 0, RoundingMode.HALF_EVEN).longValueExact();
            scores.put(p.getId(), new Score(p.getName(), score));
        }
        return scores;
    }

    /** A person's score. */
    public record Score(String name, long score) {
    }

    /**
     * How many of the sheet's counting claims are overdue (as the overdue count the screen shows:
     * every person's, n/a figures included), by the sheet's today.
     */
    public long overdueCount(String sheetId) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        if (sheet == null) {
            return 0;
        }
        LocalDate today = sheet.getToday();
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        long count = 0;
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            for (Claim c : sheetClaims) {
                if (c.getPersonId().equals(p.getId()) && p.counts(c, today)
                        && isOverdue(c, today, sheet.lateFrom(c.getDueBy(), p.gradeOn(c.getDate()), c.getDate()))) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * A sheet total from each person's figure (in cents): with three or more figures, the single
     * highest and the single lowest are left out.
     */
    static long trimmedSum(List<Long> figures) {
        long sum = 0;
        for (long f : figures) {
            sum += f;
        }
        if (figures.size() < 3) {
            return sum;
        }
        return sum - java.util.Collections.max(figures) - java.util.Collections.min(figures);
    }

    /**
     * The due-total of the counting claims dated from..to (inclusive), each at the figure it shows,
     * skipping n/a; 0.00 with nothing that counts.
     */
    public String dueTotal(String sheetId, LocalDate from, LocalDate to) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        List<Rate> sheetRates = rateChain.of(sheetId);
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        LocalDate today = sheet == null ? null : sheet.getToday();
        long due = 0;
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, ClaimStatus> asOf = statusesAsOf(sheetId, to);
        for (Claim c : sheetClaims) {
            Person p = byId.get(c.getPersonId());
            if (p == null || c.getDueBy().isBefore(from) || c.getDueBy().isAfter(to)
                    || !p.countsAs(c, asOf.get(c.getId()), today)) {
                continue;
            }
            BigDecimal figure = charged(sheet, figure(sheet, sheetClaims, sheetRates, p, c), c, p.gradeOn(c.getDate()));
            if (figure != null) {
                due += cents(figure);
            }
        }
        return format(due);
    }

    /**
     * Each person's due-total for the claims dated from..to (inclusive), by person id in the order
     * added: the counting claims' figures as {@link #dueTotal} takes them; 0.00 with nothing that counts.
     */
    public Map<Long, String> dueTotals(String sheetId, LocalDate from, LocalDate to) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        List<Rate> sheetRates = rateChain.of(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        LocalDate today = sheet == null ? null : sheet.getToday();
        Map<Long, ClaimStatus> asOf = statusesAsOf(sheetId, to);
        Map<Long, String> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            long due = 0;
            for (Claim c : sheetClaims) {
                if (!c.getPersonId().equals(p.getId()) || c.getDueBy().isBefore(from) || c.getDueBy().isAfter(to)
                        || !p.countsAs(c, asOf.get(c.getId()), today)) {
                    continue;
                }
                BigDecimal figure = charged(sheet, figure(sheet, sheetClaims, sheetRates, p, c), c, p.gradeOn(c.getDate()));
                if (figure != null) {
                    due += cents(figure);
                }
            }
            totals.put(p.getId(), format(due));
        }
        return totals;
    }

    /**
     * Each person's carried figure for a period, by person id in the order added: the figures (as
     * {@link #dueTotals} takes them) of their claims that belong to a period ending before this one
     * starts (a claim's period is the one containing its due-by) and were still OPEN or PENDING at the
     * end of this period's last day by their status log, plus their opening balance for the period;
     * 0.00 with nothing carried.
     */
    public Map<Long, String> carried(String sheetId, net.officefloor.hq.app.period.Period period,
            List<net.officefloor.hq.app.period.Period> sheetPeriods) {
        List<net.officefloor.hq.app.period.Period> earlier = sheetPeriods.stream()
                .filter(p -> p.getTo().isBefore(period.getFrom())).toList();
        Map<Long, String> carried = new LinkedHashMap<>();
        openFigures(sheetId, earlier, period.getTo()).forEach((person, due) -> carried.put(person,
                format(due + cents(period.openingOf(person)))));
        return carried;
    }

    /**
     * Each person's open figure at the end of a day, in cents by person id in the order added: the
     * figures (as {@link #dueTotals} takes them) of their counting claims that belong to one of the
     * given periods (a claim's period is the one containing its due-by) and were OPEN or PENDING at
     * the end of the day by their status log.
     */
    public Map<Long, Long> openFigures(String sheetId, List<net.officefloor.hq.app.period.Period> within,
            LocalDate day) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        List<Rate> sheetRates = rateChain.of(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        LocalDate today = sheet == null ? null : sheet.getToday();
        Map<Long, ClaimStatus> asOf = statusesAsOf(sheetId, day);
        Map<Long, Long> open = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            long due = 0;
            for (Claim c : sheetClaims) {
                if (!c.getPersonId().equals(p.getId()) || within.stream().noneMatch(e -> e.contains(c.getDueBy()))) {
                    continue;
                }
                ClaimStatus status = asOf.get(c.getId());
                if (status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) {
                    continue;
                }
                if (!p.countsAs(c, status, today)) {
                    continue;
                }
                BigDecimal figure = charged(sheet, figure(sheet, sheetClaims, sheetRates, p, c), c, p.gradeOn(c.getDate()));
                if (figure != null) {
                    due += cents(figure);
                }
            }
            open.put(p.getId(), due);
        }
        return open;
    }

    /**
     * Each claim's status at the end of a day, as its status log records it (by claim id): the
     * status of its last line made on or before the day; a claim added after the day has none.
     */
    private Map<Long, ClaimStatus> statusesAsOf(String sheetId, LocalDate day) {
        Map<Long, ClaimStatus> asOf = new java.util.HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!e.getChangedOn().isAfter(day)) {
                asOf.put(e.getClaimId(), e.getStatus());
            }
        }
        return asOf;
    }

    /** Audit how the sheet's figures moved since {@code before}; nothing when none moved. */
    public void audit(String sheetId, String user, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before.people().get(e.getKey());
            if (was != null && was.claimed().equals(now.claimed()) && was.dueTotal().equals(now.dueTotal())
                    && was.overdueTotal().equals(now.overdueTotal())) {
                continue;
            }
            audit.change("ROLLUP", sheetId, user, "person=" + now.name(), "claimed=" + now.claimed(),
                    "due-total=" + now.dueTotal(), "overdue-total=" + now.overdueTotal());
        }
        if (!Objects.equals(before.claimedTotal(), after.claimedTotal())
                || !Objects.equals(before.dueTotal(), after.dueTotal())
                || !Objects.equals(before.overdueTotal(), after.overdueTotal())) {
            audit.change("TOTALS", sheetId, user, "claimed-total=" + after.claimedTotal(),
                    "due-total=" + after.dueTotal(), "overdue-total=" + after.overdueTotal());
        }
        BigDecimal threshold = sheets.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
        if (threshold == null) {
            return;
        }
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            BigDecimal now = amountOf(e.getValue().dueTotal());
            Figures was = before.people().get(e.getKey());
            BigDecimal then = was == null ? null : amountOf(was.dueTotal());
            if (now != null && now.compareTo(threshold) > 0 && (then == null || then.compareTo(threshold) <= 0)) {
                audit.change("ALERT", sheetId, user, "name=" + e.getValue().name(),
                        "due-total=" + e.getValue().dueTotal());
            }
        }
    }

    /** A figure as an amount; null for n/a. */
    private static BigDecimal amountOf(String figure) {
        return figure == null || NA.equals(figure) ? null : new BigDecimal(figure);
    }

    /**
     * Whether a claim is overdue: open (OPEN or PENDING) and its due-by — plus the grace days of its
     * person's grade, when there are any ({@code lateFrom}) — before the sheet's today.
     */
    private static boolean isOverdue(Claim claim, LocalDate today, LocalDate lateFrom) {
        return today != null && claim.getStatus().isOpen() && !claim.isDeferredOn(today) && lateFrom != null
                && lateFrom.isBefore(today);
    }

    /**
     * The figure under a claim's late charge: its settled due, else its stated figure, else its due now (rounded by the sheet's policy date), unfloored;
     * the floor is applied after the late charge (null: n/a).
     */
    private static BigDecimal figure(Sheet sheet, List<Claim> sheetClaims, List<Rate> sheetRates, Person person,
            Claim claim) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isStated() && claim.getStatus().isBound()) {
            return claim.getStatedDue();
        }
        RoundingMode rounding = sheet == null ? RoundingMode.HALF_EVEN
                : sheet.roundingFor(roundDate(sheetClaims, claim));
        return Rate.inForceFor(sheetRates, person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(r -> claim.getAmount().multiply(r.getPct()).movePointLeft(2).setScale(2, rounding))
                .orElse(null);
    }

    /**
     * A holder's part of a claim (cents): of a settled claim, frozen as its settled due times the share / 100;
     * else the amount times the share / 100 times the rate of the holder's own grade in force on the claim's
     * date / 100, rounded like the claim (0 when their grade has no rate).
     */
    public static long holderPart(Sheet sheet, List<Claim> sheetClaims, List<Rate> sheetRates, Claim claim,
            ClaimShare share, Person holder, long wholeCents) {
        if (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null) {
            return share.partOf(wholeCents);
        }
        RoundingMode rounding = sheet == null ? RoundingMode.HALF_EVEN
                : sheet.roundingFor(roundDate(sheetClaims, claim));
        BigDecimal pct = Rate.inForceFor(sheetRates, holder.gradeOn(claim.getDate()), claim.getDate(),
                claim.getAddedSeq()).map(Rate::getPct).orElse(null);
        return share.partAt(claim.getAmount(), pct, rounding);
    }

    /** Whether a holder's part of a claim is priced: frozen (settled), or their grade has a rate on its date. */
    public static boolean pricedFor(List<Rate> sheetRates, Claim claim, Person holder) {
        return (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null)
                || Rate.inForceFor(sheetRates, holder.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                        .isPresent();
    }

    /** The date a claim's live figures round by: its own, or for a correction that of the claim it corrects. */
    private static LocalDate roundDate(List<Claim> sheetClaims, Claim claim) {
        if (!claim.isCorrection()) {
            return claim.getDate();
        }
        for (Claim c : sheetClaims) {
            if (c.getPersonId().equals(claim.getPersonId()) && claim.getCorrects().equals(c.getNumber())) {
                return c.getDate();
            }
        }
        return claim.getDate();
    }

    /** A claim's figure with its late charge on top (none for a sheet not yet stored). */
    private static BigDecimal charged(Sheet sheet, BigDecimal figure, Claim claim, String grade) {
        if (claim.isCorrection() || claim.getSettledDue() != null) {
            return figure; // a correction has no floor and no charge; a settled figure stays frozen
        }
        if (claim.isStated() && claim.getStatus().isBound()) {
            return figure; // a statement bound the due as shown then, late charge and floor included
        }
        if (sheet == null) {
            return figure == null || figure.compareTo(Sheet.DEFAULT_FLOOR) >= 0 ? figure : Sheet.DEFAULT_FLOOR;
        }
        // The floor is applied first; the late charge is worked out on the floored figure.
        return sheet.withLateCharge(sheet.floored(figure, claim.getDate()),
                claim.getStatus().isOpen() && !claim.isWaived() && !claim.isDeferredOn(sheet.getToday()),
                claim.getDate(), claim.getDueBy(), grade);
    }

    private static long cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }

    private static String format(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
