package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateLookup;
import net.officefloor.hq.app.setting.DatedSettings;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.pool.PoolService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * The sheet's figures — each person's claimed and due-total, and the sheet's claimed-total and
 * due-total — as the sheet shows them. A change captures them before it runs and, once its own
 * audit lines are recorded, {@link #record records} a ROLLUP line per person whose figures moved
 * and a TOTALS line when the sheet's totals moved.
 */
@Service
public class RollupService {

    /** A person's figures; a null due-total is n/a. The overdue-total is the due of their overdue
     *  claims added up as their due-total adds it (not held to the cap; 0.00 when none). */
    public record Figures(String name, BigDecimal claimed, BigDecimal dueTotal, BigDecimal overdueTotal) {
    }

    /** The sheet's figures at one moment: each person's, in the order they were added. */
    public record Snapshot(Map<Long, Figures> people) {

        public BigDecimal claimedTotal() {
            return people.values().stream().map(Figures::claimed)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        }

        /** Everyone's due-total added up, skipping anyone whose due-total is n/a, trimmed (see
         *  {@link #trimmedSum}). */
        public BigDecimal dueTotal() {
            return trimmedSum(people.values().stream().map(Figures::dueTotal).filter(Objects::nonNull).toList());
        }

        /** Everyone's overdue-total added up, trimmed (see {@link #trimmedSum}). */
        public BigDecimal overdueTotal() {
            return trimmedSum(people.values().stream().map(Figures::overdueTotal).toList());
        }

        /** Figures added up, leaving out the single highest and the single lowest when there are
         *  three or more. */
        static BigDecimal trimmedSum(List<BigDecimal> figures) {
            BigDecimal sum = figures.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            if (figures.size() < 3) {
                return sum;
            }
            BigDecimal lo = figures.stream().min(BigDecimal::compareTo).orElseThrow();
            BigDecimal hi = figures.stream().max(BigDecimal::compareTo).orElseThrow();
            return sum.subtract(lo).subtract(hi).setScale(2);
        }
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateLookup rates;
    private final SheetRepository sheets;
    private final Audit audit;
    private final DatedSettings dated;
    private final ClaimShareRepository shares;
    private final PoolService pools;

    public RollupService(PersonRepository people, ClaimRepository claims, RateLookup rates,
            SheetRepository sheets, Audit audit, DatedSettings dated, ClaimShareRepository shares,
            @Lazy PoolService pools) {
        this.shares = shares;
        this.pools = pools;
        this.dated = dated;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's figures now, as the current transaction sees them. */
    public Snapshot capture(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday)
                .orElseThrow(() -> new SheetNotFoundException(sheetId));
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        List<Person> everyone = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        Map<Long, BigDecimal> given = new java.util.HashMap<>();
        Map<Long, BigDecimal> held = new java.util.HashMap<>();
        shareParts(sheetId, today, everyone, all, given, held);
        Map<Long, BigDecimal> cuts = cutTotals(sheetId);
        for (Person person : everyone) {
            List<Claim> mine = all.stream().filter(c -> c.getPersonId().equals(person.getId()))
                    .filter(c -> countsLive(person, c, today)).toList();
            // a hold takes a claim out of the due figures only: it still counts toward claimed
            BigDecimal claimed = all.stream().filter(c -> c.getPersonId().equals(person.getId()))
                    .filter(c -> countsClaimed(person, c, today)).filter(c -> c.getStatus().counts())
                    .filter(c -> !c.isCorrection()).map(Claim::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
            List<Claim> late = mine.stream().filter(c -> c.getStatus().counts())
                    .filter(c -> overdue(sheetId, person, c, today)).toList();
            BigDecimal overdueTotal = uncappedDueTotal(sheetId, person, today, late);
            BigDecimal own = uncappedDueTotal(sheetId, person, today, mine);
            BigDecimal gave = given.get(person.getId());
            BigDecimal holds = held.get(person.getId());
            if (own != null && gave != null) {
                own = own.subtract(gave);
            }
            if (holds != null) {
                own = own == null ? holds : own.add(holds);
            }
            figures.put(person.getId(), new Figures(person.getName(), claimed,
                    own == null ? null : capped(sheet(sheetId), capDate(today, mine), own.setScale(2),
                            cuts.get(person.getId())),
                    overdueTotal == null ? BigDecimal.ZERO.setScale(2) : overdueTotal));
        }
        return new Snapshot(figures);
    }

    /**
     * The parts of the sheet's shared claims: for each counting claim (as its own person's due-total
     * counts it) with holders, each holder's part — the claim's amount times their share divided by 100,
     * times the rate of the holder's own grade in force on the claim's date divided by 100, rounded like
     * the claim (0.00 when that grade has no rate, which leaves an n/a due-total n/a); a settled claim's
     * parts stay frozen at its frozen due times the share divided by 100, rounded half to even — is added
     * to `held` under the holder, and the parts added up to `given` under the claim's own person. A claim
     * whose due is n/a has no parts.
     */
    private void shareParts(String sheetId, LocalDate today, List<Person> everyone, List<Claim> all,
            Map<Long, BigDecimal> given, Map<Long, BigDecimal> held) {
        List<ClaimShare> listed = shares.findBySheetIdOrderByIdAsc(sheetId);
        if (listed.isEmpty()) {
            return;
        }
        Map<Long, Person> byId = new java.util.HashMap<>();
        everyone.forEach(p -> byId.put(p.getId(), p));
        Map<Long, Claim> claimsById = new java.util.HashMap<>();
        all.forEach(c -> claimsById.put(c.getId(), c));
        for (ClaimShare share : listed) {
            Claim claim = claimsById.get(share.getClaimId());
            Person owner = claim == null ? null : byId.get(claim.getPersonId());
            if (owner == null || !byId.containsKey(share.getPersonId()) || !claim.getStatus().counts()
                    || !countsLive(owner, claim, today)) {
                continue;
            }
            BigDecimal due = countedDue(sheetId, owner, today, claim);
            if (due == null) {
                continue;
            }
            Person holder = byId.get(share.getPersonId());
            BigDecimal part;
            if (claim.getSettledDue() != null) {
                // a settled claim keeps its parts frozen: its frozen due times the share divided by 100
                part = share.partOf(due);
            } else {
                BigDecimal pct = rates.findInForce(sheetId, holder.gradeOn(claim.getDate()), claim.getDate(),
                        claim.getAddedMark()).map(r -> r.getPct()).orElse(null);
                if (pct == null) {
                    // the holder's grade has no rate on the claim's date: their part is 0.00
                    continue;
                }
                part = share.partAt(claim.getAmount(), pct, rounding(sheet(sheetId), claim));
            }
            given.merge(owner.getId(), part, BigDecimal::add);
            held.merge(share.getPersonId(), part, BigDecimal::add);
        }
    }

    /** The figure a counting claim adds to its own person's due-total (see {@link #uncappedDueTotal});
     *  null when it adds none. */
    private BigDecimal countedDue(String sheetId, Person person, LocalDate today, Claim claim) {
        BigDecimal fixed = claim.getSettledDue() != null ? claim.getSettledDue()
                : claim.isBound() ? claim.getStatedDue() : null;
        if (fixed != null) {
            return fixed;
        }
        if (claim.isBound()
                || rates.findLatest(sheetId, person.gradeOn(claim.getDate()), today, claim.getAddedMark()).isEmpty()) {
            return null;
        }
        BigDecimal live = liveDue(sheetId, person, claim);
        return live == null ? null : charged(sheet(sheetId), person, claim, live);
    }

    /** A person's score, by name: their settled figures (the due of their counting SETTLED claims that correct nothing,
     *  added up as their due-total adds it, not held to the cap) divided by 100, minus 5 for every
     *  overdue claim of theirs that counts, rounded half to even to a whole number. */
    public record Score(String name, BigDecimal score) {
    }

    /** Each person's score on the sheet's today, in list order, as the current transaction sees it. */
    public List<Score> scores(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday)
                .orElseThrow(() -> new SheetNotFoundException(sheetId));
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        List<Score> scores = new java.util.ArrayList<>();
        for (Person person : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            List<Claim> mine = all.stream().filter(c -> c.getPersonId().equals(person.getId()))
                    .filter(c -> countsLive(person, c, today)).filter(c -> c.getStatus().counts()).toList();
            List<Claim> settled = mine.stream()
                    .filter(c -> c.getStatus() == net.officefloor.hq.app.claim.ClaimStatus.SETTLED)
                    .filter(c -> !c.isCorrection()).toList();
            BigDecimal settledTotal = uncappedDueTotal(sheetId, person, today, settled);
            long late = mine.stream().filter(c -> overdue(sheetId, person, c, today)).count();
            BigDecimal raw = (settledTotal == null ? BigDecimal.ZERO : settledTotal)
                    .subtract(BigDecimal.valueOf(500L * late)).divide(BigDecimal.valueOf(100));
            scores.add(new Score(person.getName(), raw.setScale(0, java.math.RoundingMode.HALF_EVEN)));
        }
        return scores;
    }

    /**
     * Record what moved since `before`: a ROLLUP line per person whose claimed, due-total or
     * overdue-total changed (a person new since then counts as changed), then a TOTALS line when any
     * of the sheet's totals did.
     */
    public void record(String sheetId, String user, Snapshot before) {
        Snapshot after = capture(sheetId);
        for (Map.Entry<Long, Figures> entry : after.people().entrySet()) {
            Figures now = entry.getValue();
            Figures was = before.people().get(entry.getKey());
            if (was != null && same(was.claimed(), now.claimed()) && same(was.dueTotal(), now.dueTotal())
                    && same(was.overdueTotal(), now.overdueTotal())) {
                continue;
            }
            audit.change("ROLLUP", sheetId, user, "person=" + now.name(),
                    "claimed=" + text(now.claimed()), "due-total=" + text(now.dueTotal()),
                    "overdue-total=" + text(now.overdueTotal()));
        }
        if (!same(before.claimedTotal(), after.claimedTotal()) || !same(before.dueTotal(), after.dueTotal())
                || !same(before.overdueTotal(), after.overdueTotal())) {
            audit.change("TOTALS", sheetId, user, "claimed-total=" + text(after.claimedTotal()),
                    "due-total=" + text(after.dueTotal()), "overdue-total=" + text(after.overdueTotal()));
        }
        alert(sheetId, user, before, after);
    }

    /**
     * An ALERT line, in list order, for each person whose due-total went from at or below the
     * sheet's alert threshold (or none: n/a, or new since `before`) to above it. Nothing while the
     * threshold is blank (off).
     */
    private void alert(String sheetId, String user, Snapshot before, Snapshot after) {
        BigDecimal threshold = sheet(sheetId).getAlertThreshold();
        if (threshold == null) {
            return;
        }
        for (Map.Entry<Long, Figures> entry : after.people().entrySet()) {
            Figures now = entry.getValue();
            Figures was = before.people().get(entry.getKey());
            boolean wasAbove = was != null && was.dueTotal() != null && was.dueTotal().compareTo(threshold) > 0;
            boolean isAbove = now.dueTotal() != null && now.dueTotal().compareTo(threshold) > 0;
            if (isAbove && !wasAbove) {
                audit.change("ALERT", sheetId, user, "name=" + now.name(), "due-total=" + text(now.dueTotal()));
            }
        }
    }

    /** Record every person's figures (a ROLLUP line each, in list order) and the sheet's totals (a
     *  TOTALS line), whether or not they moved: the figures of a sheet just made whole (a clone). */
    public void recordAll(String sheetId, String user) {
        Snapshot now = capture(sheetId);
        for (Figures f : now.people().values()) {
            audit.change("ROLLUP", sheetId, user, "person=" + f.name(),
                    "claimed=" + text(f.claimed()), "due-total=" + text(f.dueTotal()),
                    "overdue-total=" + text(f.overdueTotal()));
        }
        audit.change("TOTALS", sheetId, user, "claimed-total=" + text(now.claimedTotal()),
                "due-total=" + text(now.dueTotal()), "overdue-total=" + text(now.overdueTotal()));
        alert(sheetId, user, new Snapshot(Map.of()), now);
    }

    /**
     * A person's due-total as the sheet shows it, held to the sheet's cap (an n/a one is not): the sum of their counting claims' figures — a
     * fixed (settled, or stated) figure always, a live one only when the grade it is claimed under (the
     * person's grade in force on its date) has a rate on the sheet's today — each with its late charge
     * on top. Null (n/a) when no such rate counts (nor one for the grade in force today) and no fixed figure counts.
     */
    public BigDecimal dueTotal(String sheetId, Person person, LocalDate today, List<Claim> mine) {
        BigDecimal sum = uncappedDueTotal(sheetId, person, today, mine);
        return sum == null ? null
                : capped(sheet(sheetId), capDate(today, mine), sum, cutTotals(sheetId).get(person.getId()));
    }

    /** Whether a claim is overdue on `today`: it is OPEN or PENDING, not deferred, and its due-by plus
     *  its grace (see {@link #overdueFrom}) is before today. */
    public boolean overdue(String sheetId, Person person, Claim claim, LocalDate today) {
        return claim.getStatus().isOutstanding() && !claim.isDeferredOn(today) && claim.getDueBy() != null
                && overdueFrom(sheetId, person, claim).isBefore(today);
    }

    /** The grace days of the claim: those in force on its date for its person's grade in force on that
     *  date; null when none. */
    public Integer grace(String sheetId, Person person, Claim claim) {
        return person == null ? null : dated.gradeGrace(sheetId, person.gradeOn(claim.getDate()), claim.getDate());
    }

    /** The date the claim's overdue time counts from: its due-by plus its grace days (when any). */
    public LocalDate overdueFrom(String sheetId, Person person, Claim claim) {
        Integer grace = grace(sheetId, person, claim);
        return grace == null ? claim.getDueBy() : claim.getDueBy().plusDays(grace);
    }

    /** A person's due-total over `mine` before the sheet's cap (see {@link #dueTotal}); null when n/a. */
    private BigDecimal uncappedDueTotal(String sheetId, Person person, LocalDate today, List<Claim> mine) {
        Sheet sheet = sheet(sheetId);
        boolean rated = rates.findInForce(sheetId, person.gradeOn(today), today).isPresent();
        boolean any = rated;
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : mine) {
            if (!claim.getStatus().counts()) {
                continue;
            }
            BigDecimal fixed = claim.getSettledDue() != null ? claim.getSettledDue()
                    : claim.isBound() ? claim.getStatedDue() // bound as shown, late charge and floor included
                            : null;
            if (fixed != null) {
                sum = sum.add(fixed);
                any = true;
            } else if (!claim.isBound()
                    && rates.findLatest(sheetId, person.gradeOn(claim.getDate()), today, claim.getAddedMark()).isPresent()) {
                // a rate that has ended by today still lets its claims count; one dated after its
                // rate's end has no figure and is skipped
                BigDecimal live = liveDue(sheetId, person, claim);
                if (live != null || rates.findInForce(sheetId, person.gradeOn(claim.getDate()), today,
                        claim.getAddedMark()).isPresent()) {
                    any = true;
                }
                if (live != null) {
                    sum = sum.add(charged(sheet, person, claim, live));
                }
            }
        }
        return any ? sum.setScale(2) : null;
    }

    /** The date whose cap holds a person's due-total: the date of their latest claim that counts among
     *  `mine`; the sheet's `today` when none counts. */
    static LocalDate capDate(LocalDate today, List<Claim> mine) {
        return mine.stream().filter(c -> c.getStatus().counts()).map(Claim::getDate)
                .max(java.util.Comparator.naturalOrder()).orElse(today);
    }

    /** A person's due-total held to the cap in force on `date` (see {@link #capDate}) less their cut
     *  total (null: none), not below 0.00: the cap covers the due-total plus the cut total. Not held
     *  when no cap is in force then. */
    private BigDecimal capped(Sheet sheet, LocalDate date, BigDecimal dueTotal, BigDecimal cutTotal) {
        BigDecimal cap = dated.cap(sheet.getId(), date);
        if (cap == null) {
            return dueTotal;
        }
        BigDecimal max = cutTotal == null ? cap : cap.subtract(cutTotal);
        if (max.signum() < 0) {
            max = BigDecimal.ZERO;
        }
        return dueTotal.compareTo(max) > 0 ? max.setScale(2) : dueTotal;
    }

    /** A person's settled-total and open-total: the due of their counting SETTLED claims (corrections
     *  included) and of their counting OPEN and PENDING claims, each added up as their due-total adds it
     *  (not held to the cap; 0.00 when none). */
    public record SettledOpen(BigDecimal settled, BigDecimal open) {
    }

    /** Each person's settled-total and open-total by person id, in list order. */
    public Map<Long, SettledOpen> settledOpen(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday)
                .orElseThrow(() -> new SheetNotFoundException(sheetId));
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, SettledOpen> result = new LinkedHashMap<>();
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        for (Person person : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            List<Claim> mine = all.stream().filter(c -> c.getPersonId().equals(person.getId()))
                    .filter(c -> countsLive(person, c, today)).filter(c -> c.getStatus().counts()).toList();
            BigDecimal settled = uncappedDueTotal(sheetId, person, today, mine.stream()
                    .filter(c -> c.getStatus() == net.officefloor.hq.app.claim.ClaimStatus.SETTLED).toList());
            BigDecimal open = uncappedDueTotal(sheetId, person, today,
                    mine.stream().filter(c -> c.getStatus().isOutstanding()).toList());
            result.put(person.getId(), new SettledOpen(settled == null ? zero : settled.setScale(2),
                    open == null ? zero : open.setScale(2)));
        }
        return result;
    }

    /** Each person's cut total by person id: their cuts across every pool (crews included) they are a
     *  member of; a pool showing no cut adds nothing. */
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Map<Long, BigDecimal> totals = new java.util.HashMap<>();
        for (PoolService.Listed pool : pools.list(sheetId)) {
            for (PoolService.Member m : pool.members()) {
                if (m.personId() != null && m.cut() != null) {
                    totals.merge(m.personId(), m.cut(), BigDecimal::add);
                }
            }
        }
        return totals;
    }

    /**
     * Whether the claim may count in a live total (the person's, the sheet's or a period's) on
     * `today`: it is not deferred on `today` (a deferred claim counts in no total), and it is not an
     * OPEN or PENDING one, bound by no statement, of a person whose retirement date `today` has
     * reached. A hold (the claim's or its person's) does not take a claim out of any total; it only
     * takes a held person's cut out of the pools.
     */
    public static boolean countsLive(Person person, Claim claim, LocalDate today) {
        if (claim.isDeferredOn(today)) {
            return false;
        }
        if (!claim.getStatus().isOutstanding() || claim.isBound() || person == null) {
            return true;
        }
        return !person.isRetiredOn(today);
    }

    /**
     * Whether the claim may count toward claimed (the person's and the sheet's claimed-total) on
     * `today`: as {@link #countsLive}.
     */
    public static boolean countsClaimed(Person person, Claim claim, LocalDate today) {
        if (claim.isDeferredOn(today)) {
            return false;
        }
        if (!claim.getStatus().isOutstanding() || claim.isBound() || person == null) {
            return true;
        }
        return !person.isRetiredOn(today);
    }

    /** The claim's live figure: its amount at the rate, in force on its date (leaving out any
     *  forward-only rate saved after the claim was added), of the person's grade in
     *  force on that date — the rate figure alone, before any late charge or floor; null (n/a) when
     *  no rate is in force then. */
    public BigDecimal liveDue(String sheetId, Person person, Claim claim) {
        Sheet sheet = sheet(sheetId);
        RoundingMode mode = rounding(sheet, claim);
        // a forward-only rate saved after the claim was added does not apply to it
        return rates.findInForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedMark())
                .map(rate -> claim.getAmount().multiply(rate.getPct()).movePointLeft(2).setScale(2, mode))
                .orElse(null);
    }

    /**
     * The claim's due as the sheet shows it: fixed once settled (the late charge frozen in), else the
     * figure a statement bound it to (its due as shown then, late charge and floor included: it no
     * longer follows the sheet's today), else its live figure held to the floor in force on its date,
     * plus the late charge on that floored figure; null (n/a) when that figure is.
     */
    public BigDecimal due(String sheetId, Person person, Claim claim) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isBound()) {
            return claim.getStatedDue();
        }
        BigDecimal figure = liveDue(sheetId, person, claim);
        return figure == null ? null : charged(sheet(sheetId), person, claim, figure);
    }

    /**
     * The due the claim would show were `pct` the rate of its grade on every date: its amount at that
     * rate (rounded as its live figure is), held to the floor, plus its late charge on that — as {@link #due}
     * shows a live figure.
     */
    public BigDecimal dueAtRate(String sheetId, Person person, Claim claim, BigDecimal pct) {
        Sheet sheet = sheet(sheetId);
        BigDecimal figure = claim.getAmount().multiply(pct).movePointLeft(2).setScale(2, rounding(sheet, claim));
        return charged(sheet, person, claim, figure);
    }

    /**
     * The due the claim would have today as an OPEN claim bound by no statement: its live figure (today's
     * rates and grades) held to the floor in force on its date, plus the late charge on that
     * as of the sheet's today; null (n/a) when its live figure is.
     */
    public BigDecimal openDue(String sheetId, Person person, Claim claim) {
        BigDecimal live = liveDue(sheetId, person, claim);
        Sheet sheet = sheet(sheetId);
        if (live == null) {
            return null;
        }
        BigDecimal held = floored(sheet, claim, live);
        return held.add(lateChargeIfOutstanding(sheet, person, claim, held, rounding(sheet, claim))).setScale(2);
    }

    /** A live figure held to the floor (see {@link #floored}), then its late charge worked out on that floored figure on top. */
    private BigDecimal charged(Sheet sheet, Person person, Claim claim, BigDecimal figure) {
        BigDecimal held = floored(sheet, claim, figure);
        return held.add(lateCharge(sheet, person, claim, held, rounding(sheet, claim))).setScale(2);
    }

    /** At least the floor in force on the claim's date, applied before the late charge; a correction has no floor. */
    private BigDecimal floored(Sheet sheet, Claim claim, BigDecimal due) {
        return (claim.isCorrection() ? due : due.max(dated.floor(sheet.getId(), claim.getDate()))).setScale(2);
    }

    /**
     * The late charge on a claim's figure (bound or live): for every full 30 days the claim is overdue on the sheet's
     * today, the late percent in force on that boundary date (its due-by plus its grace, plus 30, 60, 90 ... days) of the figure
     * plus the charges of the boundaries before it (compounding), each rounded to two decimals by `mode`, added up (a boundary whose percent is 0.00 adds nothing).
     * Never bound by a statement; 0.00 when the claim is not overdue (only an OPEN or PENDING claim past its
     * due-by is), is a correction, has its late charge waived, or its figure is n/a.
     */
    public BigDecimal lateCharge(Sheet sheet, Person person, Claim claim, BigDecimal figure, RoundingMode mode) {
        if (!claim.getStatus().isOutstanding() || claim.isDeferredOn(sheet.getToday())) {
            return BigDecimal.ZERO.setScale(2);
        }
        return lateChargeIfOutstanding(sheet, person, claim, figure, mode);
    }

    /** The late charge {@link #lateCharge} would put on the claim's figure were it OPEN, whatever its status. */
    private BigDecimal lateChargeIfOutstanding(Sheet sheet, Person person, Claim claim, BigDecimal figure,
            RoundingMode mode) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (figure == null || claim.isCorrection() || claim.isWaived()) {
            return zero;
        }
        LocalDate dueBy = overdueFrom(sheet.getId(), person, claim);
        LocalDate today = sheet.getToday();
        BigDecimal sum = zero;
        for (LocalDate boundary = dueBy.plusDays(30); !boundary.isAfter(today); boundary = boundary.plusDays(30)) {
            BigDecimal latePct = dated.latePct(sheet.getId(), boundary);
            if (latePct.signum() != 0) {
                sum = sum.add(figure.add(sum).multiply(latePct).movePointLeft(2).setScale(2, mode));
            }
        }
        return sum;
    }

    /**
     * How the claim's live figures round: by the sheet's rounding mode in force on the date it rounds
     * by when one is; else half up when it is dated before the sheet's policy date
     * (its today when blank), half to even on or after it. A correction rounds by the date of the
     * claim it corrects.
     */
    public RoundingMode rounding(Sheet sheet, Claim claim) {
        LocalDate date = roundingDate(claim,
                claim.getCorrects() == null ? List.of()
                        : claims.findBySheetIdAndPersonIdOrderByIdDesc(sheet.getId(), claim.getPersonId()));
        RoundingMode mode = dated.roundingMode(sheet.getId(), date);
        if (mode != null) {
            return mode;
        }
        return date.isBefore(sheet.policyDateInForce()) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /** The date the claim rounds by: its own, or for a correction the date of the claim it corrects
     *  (found among `others`, the sheet's claims); its own when that claim is not found. */
    public static LocalDate roundingDate(Claim claim, List<Claim> others) {
        if (claim.getCorrects() == null) {
            return claim.getDate();
        }
        return others.stream().filter(c -> c.getPersonId().equals(claim.getPersonId()))
                .filter(c -> claim.getCorrects().equals(c.getNumber())).map(Claim::getDate)
                .findFirst().orElse(claim.getDate());
    }

    private Sheet sheet(String sheetId) {
        return sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String text(BigDecimal n) {
        return n == null ? "n/a" : n.setScale(2).toPlainString();
    }
}
