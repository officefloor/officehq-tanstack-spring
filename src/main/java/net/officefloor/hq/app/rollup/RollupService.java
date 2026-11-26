package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.LateCharge;
import net.officefloor.hq.app.claim.Rounding;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out each person's claimed and due-total, and the sheet's totals, as the screen shows them,
 * so a change can audit the figures it moved: a change takes a {@link #snapshot} before it alters
 * anything and hands it to {@link #recordChanges} once done, which records (on commit) one ROLLUP
 * line per person whose figures moved, in the order they were added, then a TOTALS line when the
 * sheet's totals moved (its due-total and overdue-total trimmed: see {@link #trimmedSum}), then,
 * when the sheet has an alert threshold, one ALERT line per person (in list order) whose due-total
 * went from at or below it (or none) to above it. The overdue-totals (the dues, late charge included, of each person's counting
 * OPEN or PENDING claims past their due-by, uncapped) are among the figures: a change of today that
 * moves a claim into or out of overdue moves them.
 */
@Service
public class RollupService {

    /**
     * A person's figures, as shown: two decimals, a due-total of none shown as n/a, held to the sheet's cap
     * less their cut total (not below 0.00);
     * and their score (see {@link #scoreOf}).
     */
    public record Figures(String name, String claimed, String dueTotal, String overdueTotal, String score) {}

    /** Everyone's figures (by person id, in the order they were added) and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal, String overdueTotal) {}

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetRepository sheets;
    private final Audit audit;
    private final ClaimShareRepository shares;
    /** The pools, for each person's cut total (the cap covers it with their due-total); late-bound, as the pools read the sheet. */
    private final ObjectProvider<PoolService> pools;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
                         SheetRepository sheets, Audit audit, ClaimShareRepository shares,
                         ObjectProvider<PoolService> pools) {
        this.shares = shares;
        this.pools = pools;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * Locks the sheet (so changes to it, and so their figures, follow one another) and takes its
     * figures as they stand. Call it before the change alters anything.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Snapshot snapshot(String sheetId) {
        sheets.findForUpdate(sheetId);
        return take(sheetId);
    }

    /** Everyone's figures as they stand now, without locking the sheet: for reading only. */
    @Transactional(readOnly = true)
    public Snapshot current(String sheetId) {
        return take(sheetId);
    }

    /** Records the figures the change moved since {@code before}, after the change's own lines. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChanges(String sheetId, String user, Snapshot before) {
        people.flush();
        Snapshot after = take(sheetId);
        String prefix = " sheet=" + sheetId + " by=" + user.strip();
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before.people().get(e.getKey());
            if (was == null || !was.claimed().equals(now.claimed()) || !was.dueTotal().equals(now.dueTotal())
                    || !was.overdueTotal().equals(now.overdueTotal())) {
                audit.recordOnCommit("ROLLUP" + prefix + " person=" + now.name()
                        + " claimed=" + now.claimed() + " due-total=" + now.dueTotal()
                        + " overdue-total=" + now.overdueTotal());
            }
        }
        if (!before.claimedTotal().equals(after.claimedTotal()) || !before.dueTotal().equals(after.dueTotal())
                || !before.overdueTotal().equals(after.overdueTotal())) {
            audit.recordOnCommit("TOTALS" + prefix + " claimed-total=" + after.claimedTotal()
                    + " due-total=" + after.dueTotal() + " overdue-total=" + after.overdueTotal());
        }
        BigDecimal threshold = sheets.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
        if (threshold != null) {
            for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
                Figures now = e.getValue();
                Figures was = before.people().get(e.getKey());
                if (above(now.dueTotal(), threshold) && (was == null || !above(was.dueTotal(), threshold))) {
                    audit.recordOnCommit("ALERT" + prefix + " name=" + now.name() + " due-total=" + now.dueTotal());
                }
            }
        }
    }

    /** Everyone's figures on the sheet as they stand, by person id; records nothing. */
    @Transactional(readOnly = true)
    public Map<Long, Figures> figures(String sheetId) {
        return take(sheetId).people();
    }

    /**
     * Each person's cut total now (by person id; none: left out), which the cap covers with their
     * due-total; empty when the sheet has never had a cap (nothing then depends on it).
     */
    public Map<Long, BigDecimal> cutTotals(String sheetId, Sheet sheet) {
        if (sheet == null || !sheet.hasAnyCap()) return Map.of();
        return pools.getObject().cutTotals(sheetId);
    }

    /** The date of the latest of these claims (the one whose cap a person's due-total is held to); none for none. */
    public static LocalDate latestDate(java.util.Collection<Claim> claims) {
        LocalDate latest = null;
        for (Claim c : claims) {
            if (c.getDate() != null && (latest == null || c.getDate().isAfter(latest))) latest = c.getDate();
        }
        return latest;
    }

    private Snapshot take(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        List<Claim> all = claims.findBySheetIdOrderByListedDescIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = money(BigDecimal.ZERO);
        List<BigDecimal> dues = new ArrayList<>();
        List<BigDecimal> overdues = new ArrayList<>();
        // A shared claim's holders each take their part of its due (that of the claim's own person,
        // counting for them): the claim's own person keeps the rest.
        Map<Long, List<ClaimShare>> sharesOf = new LinkedHashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            sharesOf.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        List<Person> everyone = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, BigDecimal> cuts = cutTotals(sheetId, sheet);
        Map<Long, BigDecimal> dueOfClaim = new LinkedHashMap<>();
        Map<Long, Object[]> own = new LinkedHashMap<>();
        for (Person person : everyone) {
            List<Claim> counting = new ArrayList<>();
            for (Claim c : all) {
                if (Objects.equals(c.getPersonId(), person.getId()) && c.countsFor(person, today)) {
                    counting.add(c);
                }
            }
            BigDecimal[] overdue = {money(BigDecimal.ZERO)};
            BigDecimal[] settled = {money(BigDecimal.ZERO)};
            int[] overdueCount = {0};
            BigDecimal due = dueTotalOf(sheetId, person, counting, today, sheet, overdue, settled, overdueCount,
                    sharesOf.isEmpty() ? null : dueOfClaim);
            own.put(person.getId(), new Object[] {due, overdue[0], settled[0], overdueCount[0], latestDate(counting)});
        }
        Map<Long, BigDecimal> parts = new LinkedHashMap<>();
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : everyone) byId.put(p.getId(), p);
        for (Map.Entry<Long, BigDecimal> e : dueOfClaim.entrySet()) {
            Claim claim = claimOf(all, e.getKey());
            if (claim == null) continue;
            for (ClaimShare s : sharesOf.getOrDefault(e.getKey(), List.of())) {
                BigDecimal part = partOf(sheetId, sheet, claim, s, byId.get(s.getPersonId()), e.getValue());
                if (part == null) continue; // the holder's grade has no rate: a part of 0.00
                parts.merge(s.getPersonId(), part, BigDecimal::add);
                parts.merge(claim.getPersonId(), part.negate(), BigDecimal::add);
            }
        }
        for (Person person : everyone) {
            BigDecimal claimed = money(BigDecimal.ZERO);
            for (Claim c : all) {
                if (!Objects.equals(c.getPersonId(), person.getId()) || !c.countsInClaimed(person, today)) {
                    continue; // a hold leaves a claim in claimed; only its due leaves the totals
                }
                if (c.isCorrection()) {
                    continue; // claimed leaves out claims that correct another
                }
                claimed = claimed.add(c.getAmount());
            }
            Object[] mine = own.get(person.getId());
            BigDecimal due = (BigDecimal) mine[0];
            BigDecimal overdue = (BigDecimal) mine[1];
            BigDecimal part = parts.get(person.getId());
            if (part != null) {
                due = (due == null ? money(BigDecimal.ZERO) : due).add(part);
            }
            if (sheet != null) {
                due = sheet.capped(due, cuts.get(person.getId()), (LocalDate) mine[4]);
            }
            claimedTotal = claimedTotal.add(claimed);
            if (due != null) {
                dues.add(due);
            }
            overdues.add(overdue);
            figures.put(person.getId(), new Figures(person.getName(), show(claimed),
                    due == null ? "n/a" : show(due), show(overdue), scoreOf((BigDecimal) mine[2], (Integer) mine[3])));
        }
        return new Snapshot(figures, show(claimedTotal), show(trimmedSum(dues)), show(trimmedSum(overdues)));
    }

    /**
     * The sheet-level sum of the people's figures: when three or more people have a figure, the single
     * highest and the single lowest are left out; otherwise they are all added up.
     */
    private static Claim claimOf(List<Claim> all, Long claimId) {
        for (Claim c : all) {
            if (c.getId().equals(claimId)) return c;
        }
        return null;
    }

    /**
     * A holder's part of a shared claim: a SETTLED claim keeps its parts frozen (its settled due
     * times the share divided by 100); otherwise the claim's amount times the share divided by 100,
     * times the rate of the holder's own grade in force on the claim's date divided by 100, rounded
     * like the claim. None (a part of 0.00) when the holder's grade has no rate then.
     */
    private BigDecimal partOf(String sheetId, Sheet sheet, Claim claim, ClaimShare share, Person holder,
                              BigDecimal due) {
        if (claim.getStatus() == ClaimStatus.SETTLED) {
            return share.partOf(due);
        }
        if (holder == null) return null;
        return rates.forClaim(sheetId, holder.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(pct -> claim.getAmount().multiply(share.getShare()).movePointLeft(2).multiply(pct)
                        .movePointLeft(2).setScale(2, Rounding.modeFor(sheet, Rounding.dateOf(claim, claims))))
                .orElse(null);
    }

    static BigDecimal trimmedSum(List<BigDecimal> figures) {
        BigDecimal sum = money(BigDecimal.ZERO);
        for (BigDecimal f : figures) {
            sum = sum.add(f);
        }
        if (figures.size() >= 3) {
            sum = sum.subtract(Collections.max(figures)).subtract(Collections.min(figures));
        }
        return sum;
    }

    /**
     * A person's due-total: the sum of their counting claims' figures (settled, else stated, else
     * live at the rate in force on the claim's date; none adds nothing), each
     * with its late charge on top while OPEN or PENDING and overdue, then at least the floor in force on its date (not a settled figure or a correction). None (n/a) when the grade in force today
     * has no rate today and no counting claim has a figure. Not yet held to the sheet's cap.
     */
    private BigDecimal dueTotalOf(String sheetId, Person person, List<Claim> counting, LocalDate today,
                                  Sheet sheet, BigDecimal[] overdue, BigDecimal[] settled, int[] overdueCount,
                                  Map<Long, BigDecimal> dueOfClaim) {
        boolean rateToday = today != null && rates.inForce(sheetId, person.gradeOn(today), today).isPresent();
        boolean anyFixed = counting.stream().anyMatch(c -> c.getSettledDue() != null
                || (c.isBound() && c.getStatedDue() != null));
        BigDecimal sum = money(BigDecimal.ZERO);
        boolean anyFigure = false;
        for (Claim c : counting) {
            if (LateCharge.isOverdue(c, sheet, person.gradeOn(c.getDate()), today)) {
                overdueCount[0]++;
            }
            BigDecimal figure;
            if (c.getSettledDue() != null) {
                figure = c.getSettledDue();
            } else if (c.isBound()) {
                figure = c.getStatedDue();
            } else {
                figure = rates.forClaim(sheetId, person.gradeOn(c.getDate()), c.getDate(), c.getAddedSeq())
                        .map(pct -> Rounding.due(c.getAmount(), pct,
                                Rounding.modeFor(sheet, Rounding.dateOf(c, claims))))
                        .orElse(null);
            }
            if (figure != null) {
                anyFigure = true;
                BigDecimal withCharge = LateCharge.withCharge(c, figure, sheet, person.gradeOn(c.getDate()));
                sum = sum.add(withCharge);
                if (dueOfClaim != null) {
                    dueOfClaim.put(c.getId(), withCharge);
                }
                if (c.getStatus() == ClaimStatus.SETTLED && !c.isCorrection()) {
                    settled[0] = settled[0].add(withCharge);
                }
                if (LateCharge.isOverdue(c, sheet, person.gradeOn(c.getDate()), today)) {
                    overdue[0] = overdue[0].add(withCharge);
                }
            }
        }
        return rateToday || anyFixed || anyFigure ? sum : null;
    }


    /**
     * A person's score: their settled figures (the dues of their counting SETTLED claims that correct nothing) divided by 100,
     * minus 5 for every counting overdue claim, rounded half to even to a whole number.
     */
    static String scoreOf(BigDecimal settled, int overdueCount) {
        return settled.movePointLeft(2).subtract(BigDecimal.valueOf(5L * overdueCount))
                .setScale(0, RoundingMode.HALF_EVEN).toPlainString();
    }

    /** Whether a shown due-total (n/a: none) is above the threshold. */
    private static boolean above(String dueTotal, BigDecimal threshold) {
        return !"n/a".equals(dueTotal) && new BigDecimal(dueTotal).compareTo(threshold) > 0;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String show(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
