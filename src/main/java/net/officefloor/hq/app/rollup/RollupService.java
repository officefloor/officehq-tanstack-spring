package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLog;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.SnapshotLine;
import net.officefloor.hq.app.person.SnapshotLineRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's figures as the screen shows them — each person's claimed and due-total (held to the
 * sheet's cap), and the
 * sheet's claimed-total and due-total — and the ROLLUP / TOTALS audit lines that follow a change
 * that moves any of them.
 */
@Service
public class RollupService {

    /**
     * One person's figures: claimed (two decimals), due-total (two decimals or n/a) and overdue-total
     * (two decimals: the dues of their counting overdue claims, skipping n/a), settled-total and
     * open-total (two decimals: the dues of their SETTLED, and of their counting open, claims — less the
     * parts their holders hold, plus the parts they hold of such claims — skipping n/a).
     */
    public record Figures(String name, String claimed, String dueTotal, String overdueTotal, String settledTotal,
            String openTotal) {
    }

    /** Every person's figures, in list order, and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal, String overdueTotal) {
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetRepository sheets;
    private final ApplicationEventPublisher events;
    private final ClaimLogRepository logs;
    private final SheetParentRepository parents;
    private final SnapshotLineRepository snapshotLines;
    private final net.officefloor.hq.app.rate.RateVersionRepository rateVersions;
    private final net.officefloor.hq.app.claim.ClaimShareRepository shares;
    private final org.springframework.beans.factory.ObjectProvider<net.officefloor.hq.app.pool.PoolService> pools;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
            SheetRepository sheets, ApplicationEventPublisher events, ClaimLogRepository logs,
            SheetParentRepository parents, SnapshotLineRepository snapshotLines,
            net.officefloor.hq.app.rate.RateVersionRepository rateVersions,
            net.officefloor.hq.app.claim.ClaimShareRepository shares,
            org.springframework.beans.factory.ObjectProvider<net.officefloor.hq.app.pool.PoolService> pools) {
        this.shares = shares;
        this.pools = pools;
        this.rateVersions = rateVersions;
        this.snapshotLines = snapshotLines;
        this.parents = parents;
        this.logs = logs;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    /**
     * Run a change and follow its own audit lines with the rollup lines for whatever figures it
     * moved. Runs in the caller's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T tracking(String sheetId, String user, Supplier<T> change) {
        Snapshot before = snapshot(sheetId);
        T result = change.get();
        people.flush();
        audit(sheetId, user, before, snapshot(sheetId));
        return result;
    }

    /** Each person's cut total as it stands now, by person id: their cuts across every pool (a pool showing no cuts adds nothing). */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Map<Long, BigDecimal> out = new java.util.HashMap<>();
        if (sheets.findById(sheetId).isEmpty()) {
            return out;
        }
        for (net.officefloor.hq.app.pool.PoolService.MemberCut m : pools.getObject().currentCuts(sheetId)) {
            if (m.personId() != null && m.cut() != null) {
                out.merge(m.personId(), m.cut(), BigDecimal::add);
            }
        }
        return out;
    }

    /** The sheet's figures as the store holds them now. */
    @Transactional(readOnly = true)
    public Snapshot snapshot(String sheetId) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        LocalDate today = sheet == null ? null : sheet.getToday();
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = zero();
        List<BigDecimal> dueFigures = new java.util.ArrayList<>();
        List<BigDecimal> overdueFigures = new java.util.ArrayList<>();
        List<Person> everyone = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Parts parts = parts(sheetId, everyone, all, today);
        Map<Long, BigDecimal> cutTotals = sheet == null ? Map.of() : cutTotals(sheetId);
        for (Person p : everyone) {
            BigDecimal claimed = zero();
            BigDecimal due = zero();
            BigDecimal overdue = zero();
            BigDecimal settled = zero();
            BigDecimal open = zero();
            boolean anyFixed = false;
            LocalDate latest = null;
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId())) {
                    continue;
                }
                if (c.getCorrects() == null && countsClaimed(p, c, today)) {
                    // A correction is left out of claimed; its due still counts. A hold leaves
                    // nothing out of the totals.
                    claimed = claimed.add(c.getAmount());
                }
                if (!counts(p, c, today)) {
                    continue;
                }
                if (latest == null || c.getDate().isAfter(latest)) {
                    latest = c.getDate();
                }
                BigDecimal figure = due(sheetId, p, c);
                if (figure != null) {
                    // The holders' parts of a shared claim are left out of its own person's due-total.
                    BigDecimal own = figure.subtract(parts.given().getOrDefault(c.getId(), zero()));
                    due = due.add(own);
                    if (c.getStatus() == ClaimStatus.SETTLED) {
                        settled = settled.add(own);
                    } else if (c.getStatus().isOpen()) {
                        open = open.add(own);
                    }
                    if (overdue(sheet, p, c, today)) {
                        overdue = overdue.add(figure);
                    }
                }
                if (c.getSettledDue() != null || (c.isBound() && c.getStatedDue() != null)
                        || (figure != null && today != null && !c.getDate().isAfter(today))) {
                    // A fixed figure, or a figure at a grade the person had up to today, keeps the total.
                    anyFixed = true;
                }
            }
            List<BigDecimal> held = parts.held().getOrDefault(p.getId(), List.of());
            for (BigDecimal part : held) {
                // A part of a claim shared with them is a figure that keeps the total.
                due = due.add(part);
                open = open.add(part);
                anyFixed = true;
            }
            for (BigDecimal part : parts.heldSettled().getOrDefault(p.getId(), List.of())) {
                // A part of a settled shared claim is settled, not open.
                open = open.subtract(part);
                settled = settled.add(part);
            }
            boolean rateToday = today != null && rateInForce(sheetId, p.gradeOn(today), today).isPresent();
            // The due-total is held to the cap in force on the date of the person's latest claim that counts,
            // less the person's cut total (n/a is never capped).
            if (sheet != null) {
                due = sheet.capped(due, cutTotals.get(p.getId()), latest);
            }
            String dueText = !rateToday && !anyFixed ? "n/a" : due.setScale(2).toPlainString();
            if (!"n/a".equals(dueText)) {
                dueFigures.add(due);
            }
            claimedTotal = claimedTotal.add(claimed);
            overdueFigures.add(overdue);
            figures.put(p.getId(), new Figures(p.getName(), claimed.setScale(2).toPlainString(), dueText,
                    overdue.setScale(2).toPlainString(), settled.setScale(2).toPlainString(),
                    open.setScale(2).toPlainString()));
        }
        return new Snapshot(figures, claimedTotal.setScale(2).toPlainString(), trimmedSum(dueFigures).toPlainString(),
                trimmedSum(overdueFigures).toPlainString());
    }

    /**
     * The parts of the sheet's shared claims that count: by claim id, the parts its holders hold (taken
     * out of its own person's figures), and by holder's person id, the parts they hold.
     */
    public record Parts(Map<Long, BigDecimal> given, Map<Long, List<BigDecimal>> held,
            Map<Long, List<BigDecimal>> heldSettled) {
        public Parts(Map<Long, BigDecimal> given, Map<Long, List<BigDecimal>> held) {
            this(given, held, Map.of());
        }
    }

    /**
     * The parts of the shared claims among {@code all} that count on {@code today} (see {@link #counts},
     * for the claim's own person): each holder's part is the claim's amount times their share divided by
     * 100, times the rate of the holder's own grade in force on the claim's date divided by 100, rounded
     * like the claim (0.00 when their grade has no rate); a settled claim keeps its parts as frozen (its
     * settled due times the share divided by 100); a claim with no due (n/a) gives no parts.
     */
    public Parts parts(String sheetId, List<Person> everyone, List<Claim> all, LocalDate today) {
        Map<Long, BigDecimal> given = new java.util.HashMap<>();
        Map<Long, List<BigDecimal>> held = new java.util.HashMap<>();
        Map<Long, List<BigDecimal>> heldSettled = new java.util.HashMap<>();
        List<net.officefloor.hq.app.claim.ClaimShare> list = shares.findBySheetIdOrderByIdAsc(sheetId);
        if (list.isEmpty()) {
            return new Parts(given, held);
        }
        Map<Long, Person> byId = new java.util.HashMap<>();
        everyone.forEach(p -> byId.put(p.getId(), p));
        Map<Long, Claim> claimsById = new java.util.HashMap<>();
        all.forEach(c -> claimsById.put(c.getId(), c));
        Map<Long, BigDecimal> dues = new java.util.HashMap<>();
        Book book = live(sheetId);
        for (net.officefloor.hq.app.claim.ClaimShare s : list) {
            Claim c = claimsById.get(s.getClaimId());
            Person owner = c == null ? null : byId.get(c.getPersonId());
            if (owner == null || !byId.containsKey(s.getPersonId()) || !counts(owner, c, today)) {
                continue;
            }
            BigDecimal due = dues.computeIfAbsent(c.getId(), k -> due(sheetId, owner, c));
            if (due == null) {
                continue;
            }
            BigDecimal part;
            if (c.getSettledDue() != null) {
                // A settled claim keeps its parts as frozen: its settled due times the share divided by 100.
                part = s.partOf(due);
            } else {
                part = holderPart(book, byId.get(s.getPersonId()), c, s.getShare());
                if (part == null) {
                    // The holder's grade has no rate: their part is 0.00, and nothing is taken out.
                    continue;
                }
            }
            given.merge(c.getId(), part, BigDecimal::add);
            held.computeIfAbsent(s.getPersonId(), k -> new java.util.ArrayList<>()).add(part);
            if (c.getStatus() == ClaimStatus.SETTLED) {
                heldSettled.computeIfAbsent(s.getPersonId(), k -> new java.util.ArrayList<>()).add(part);
            }
        }
        return new Parts(given, held, heldSettled);
    }

    /**
     * A holder's part of an unsettled shared claim: the claim's amount times their share divided by 100,
     * times the rate of the holder's own grade in force on the claim's date divided by 100, rounded like
     * the claim. Null when the holder's grade has no rate (a part of 0.00).
     */
    private BigDecimal holderPart(Book book, Person holder, Claim c, BigDecimal share) {
        RoundingMode mode = rounding(book, book.sheet(), c);
        return book.rateForClaim(holder.gradeOn(c.getDate()), c.getDate(), c.getAddedSeq())
                .map(Rate::getPct)
                .map(pct -> c.getAmount().multiply(share).multiply(pct).movePointLeft(4).setScale(2, mode))
                .orElse(null);
    }

    /**
     * A sheet's due-total or overdue-total: the people's figures added up, leaving out the single
     * highest and the single lowest when there are three or more figures.
     */
    public static BigDecimal trimmedSum(List<BigDecimal> figures) {
        List<BigDecimal> sorted = figures.stream().sorted().toList();
        List<BigDecimal> kept = sorted.size() >= 3 ? sorted.subList(1, sorted.size() - 1) : sorted;
        return kept.stream().reduce(zero(), BigDecimal::add).setScale(2);
    }

    /** How many of the sheet's claims that count are overdue (see {@link #overdue}), as the store holds them now. */
    @Transactional(readOnly = true)
    public int overdueCount(String sheetId) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        LocalDate today = sheet == null ? null : sheet.getToday();
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        int count = 0;
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            for (Claim c : all) {
                if (c.getPersonId().equals(p.getId()) && counts(p, c, today) && overdue(sheet, p, c, today)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * A claim is overdue when it is open (OPEN or PENDING), not deferred, and its due-by plus the grace
     * days (see {@link #overdueFrom}) is before the sheet's today.
     */
    private static boolean overdue(Sheet sheet, Person p, Claim c, LocalDate today) {
        LocalDate from = overdueFrom(sheet, p, c);
        return today != null && c.getStatus().isOpen() && !c.isDeferredOn(today) && from != null && from.isBefore(today);
    }

    /**
     * The date a claim's lateness counts from: its due-by plus the grace days in force on the claim's
     * date for its person's grade in force on that date (none: its due-by). Null when it has no due-by.
     */
    public static LocalDate overdueFrom(Sheet sheet, Person p, Claim c) {
        LocalDate dueBy = c.getDueBy();
        if (dueBy == null || sheet == null || p == null) {
            return dueBy;
        }
        return dueBy.plusDays(sheet.graceFor(p.gradeOn(c.getDate()), c.getDate()));
    }

    /**
     * The due-total of the counting claims due from..to (inclusive), as the period shows it: the
     * sum of every person's due-total for it (see {@link #personDueTotals}).
     */
    @Transactional(readOnly = true)
    public BigDecimal dueTotal(String sheetId, LocalDate from, LocalDate to) {
        return personDueTotals(sheetId, from, to).values().stream().reduce(zero(), BigDecimal::add).setScale(2);
    }

    /**
     * Each person's due-total for from..to (inclusive), for every person on the sheet in list order:
     * the due (as shown now) of their claims whose due-by falls in it (a claim belongs to the period of its due-by) that counted by the status
     * they had at the end of {@code to} (see {@link #countsAsOf}) added up, skipping those with none (n/a).
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> personDueTotals(String sheetId, LocalDate from, LocalDate to) {
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Map<Long, ClaimStatus> statusAtEnd = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getDate().isAfter(to)) {
                statusAtEnd.put(l.getClaimId(), l.getStatus());
            }
        }
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal total = zero();
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || !countsAsOf(p, c, statusAtEnd.get(c.getId()), today)
                        || c.getDueBy().isBefore(from) || c.getDueBy().isAfter(to)) {
                    continue;
                }
                BigDecimal figure = due(sheetId, p, c);
                if (figure != null) {
                    total = total.add(figure);
                }
            }
            totals.put(p.getId(), total.setScale(2));
        }
        return totals;
    }

    /**
     * Each person's carried figure for the period from..to (inclusive), for every person on the sheet in
     * list order: the due (as shown now) of their claims that belong to a period ending before
     * {@code from} (a claim belongs to the period of its due-by; {@code ends} gives each period's from and
     * to dates) and were still open (OPEN or PENDING) at the end of {@code to} by their status log, and
     * counted then (see {@link #countsAsOf}), added up, skipping those with none (n/a).
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> personCarried(String sheetId, LocalDate from, LocalDate to,
            List<LocalDate[]> periodRanges) {
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Map<Long, ClaimStatus> statusAtEnd = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getDate().isAfter(to)) {
                statusAtEnd.put(l.getClaimId(), l.getStatus());
            }
        }
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal total = zero();
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || c.getDueBy() == null) {
                    continue;
                }
                LocalDate dueBy = c.getDueBy();
                LocalDate[] home = periodRanges.stream()
                        .filter(r -> !dueBy.isBefore(r[0]) && !dueBy.isAfter(r[1])).findFirst().orElse(null);
                if (home == null || !home[1].isBefore(from)) {
                    continue;
                }
                ClaimStatus status = statusAtEnd.get(c.getId());
                if (status == null || !status.isOpen() || !countsAsOf(p, c, status, today)) {
                    continue;
                }
                BigDecimal figure = due(sheetId, p, c);
                if (figure != null) {
                    total = total.add(figure);
                }
            }
            totals.put(p.getId(), total.setScale(2));
        }
        return totals;
    }

    /**
     * Each person's open figure at the end of {@code end}, for every person on the sheet in list order:
     * the due (as shown now) of their claims that belong to one of {@code periodRanges} (a claim belongs
     * to the period of its due-by; each range is a period's from and to dates) and were still open (OPEN
     * or PENDING) at the end of {@code end} by their status log, and counted then (see {@link #countsAsOf}),
     * added up, skipping those with none (n/a).
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> personOpenAt(String sheetId, LocalDate end, List<LocalDate[]> periodRanges) {
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Map<Long, ClaimStatus> statusAtEnd = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getDate().isAfter(end)) {
                statusAtEnd.put(l.getClaimId(), l.getStatus());
            }
        }
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal total = zero();
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || c.getDueBy() == null) {
                    continue;
                }
                LocalDate dueBy = c.getDueBy();
                if (periodRanges.stream().noneMatch(r -> !dueBy.isBefore(r[0]) && !dueBy.isAfter(r[1]))) {
                    continue;
                }
                ClaimStatus status = statusAtEnd.get(c.getId());
                if (status == null || !status.isOpen() || !countsAsOf(p, c, status, today)) {
                    continue;
                }
                BigDecimal figure = due(sheetId, p, c);
                if (figure != null) {
                    total = total.add(figure);
                }
            }
            totals.put(p.getId(), total.setScale(2));
        }
        return totals;
    }

    /**
     * Publish one SCORE line per person, in list order, with the score as it stands now: their
     * settled-total (the dues of their SETTLED claims that count and correct nothing, skipping n/a) divided by 100, minus 5 for
     * every overdue claim of theirs that counts, rounded half to even to a whole number. Written, while the
     * sheet's score log is on, when the sheet's today is about to change, for the day being left.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditScores(String sheetId, String user) {
        String by = user.strip();
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        LocalDate today = sheet == null ? null : sheet.getToday();
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal settled = zero();
            int overdueCount = 0;
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || !counts(p, c, today)) {
                    continue;
                }
                if (c.getStatus() == ClaimStatus.SETTLED && c.getCorrects() == null) {
                    // A correction is left out of the score's settled figures.
                    BigDecimal figure = due(sheetId, p, c);
                    if (figure != null) {
                        settled = settled.add(figure.setScale(2, java.math.RoundingMode.HALF_UP));
                    }
                }
                if (overdue(sheet, p, c, today)) {
                    overdueCount++;
                }
            }
            BigDecimal score = settled.movePointLeft(2).subtract(BigDecimal.valueOf(5L * overdueCount))
                    .setScale(0, java.math.RoundingMode.HALF_EVEN);
            events.publishEvent(new AuditEvent("SCORE", sheetId, by, "name=" + p.getName(),
                    "score=" + score.toPlainString()));
        }
    }

    /**
     * Publish one SNAPSHOT line per person, in list order, with the due-total as it stands now: written
     * when the sheet's today is about to change, for the day being left. Each is also kept as the
     * person's snapshot line (the day being left and the due-total).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditSnapshot(String sheetId, String user) {
        String by = user.strip();
        LocalDate day = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        snapshot(sheetId).people().forEach((id, f) -> {
            if (day != null) {
                snapshotLines.save(new SnapshotLine(sheetId, id, day, f.dueTotal()));
            }
            events.publishEvent(new AuditEvent("SNAPSHOT", sheetId, by, "name=" + f.name(),
                    "due-total=" + f.dueTotal()));
        });
    }

    /**
     * Publish a ROLLUP line per person whose figures moved, then TOTALS if the sheet's totals moved, then
     * an ALERT line, in list order, per person whose due-total went from at or below the sheet's alert
     * threshold (or none) to above it.
     */
    private void audit(String sheetId, String user, Snapshot before, Snapshot after) {
        String by = user.strip();
        after.people().forEach((id, now) -> {
            Figures then = before.people().get(id);
            if (then == null || !then.claimed().equals(now.claimed()) || !then.dueTotal().equals(now.dueTotal())
                    || !then.overdueTotal().equals(now.overdueTotal())) {
                events.publishEvent(new AuditEvent("ROLLUP", sheetId, by,
                        "person=" + now.name(), "claimed=" + now.claimed(), "due-total=" + now.dueTotal(),
                        "overdue-total=" + now.overdueTotal()));
            }
        });
        if (!Objects.equals(before.claimedTotal(), after.claimedTotal())
                || !Objects.equals(before.dueTotal(), after.dueTotal())
                || !Objects.equals(before.overdueTotal(), after.overdueTotal())) {
            events.publishEvent(new AuditEvent("TOTALS", sheetId, by,
                    "claimed-total=" + after.claimedTotal(), "due-total=" + after.dueTotal(),
                    "overdue-total=" + after.overdueTotal()));
        }
        BigDecimal threshold = sheets.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
        if (threshold != null) {
            after.people().forEach((id, now) -> {
                Figures then = before.people().get(id);
                if (above(now.dueTotal(), threshold) && (then == null || !above(then.dueTotal(), threshold))) {
                    events.publishEvent(new AuditEvent("ALERT", sheetId, by,
                            "name=" + now.name(), "due-total=" + now.dueTotal()));
                }
            });
        }
    }

    /** Whether a shown due-total (two decimals, or n/a) is above the threshold. */
    private static boolean above(String dueTotal, BigDecimal threshold) {
        return !"n/a".equals(dueTotal) && new BigDecimal(dueTotal).compareTo(threshold) > 0;
    }

    /**
     * Whether a claim counts by the status it had at some past moment ({@code status}; null: it did
     * not exist yet), unless deferred now on {@code today} (a deferral takes effect once no statement binds the
     * claim, whatever its status): SETTLED counts; open (OPEN or PENDING) counts unless still open now, its person's retirement date reached on {@code today} and not bound
     * by a statement (a retirement leaves out only the claims open now). A hold leaves nothing out.
     */
    public static boolean countsAsOf(Person p, Claim c, ClaimStatus status, LocalDate today) {
        return !c.isDeferredOn(today) && (status == ClaimStatus.SETTLED
                || (status != null && status.isOpen()
                        && (c.isBound() || !c.getStatus().isOpen() || !leftOut(p, c, today))));
    }

    /**
     * No claim deferred on {@code today} counts (see {@link Claim#isDeferredOn}: a statement's binding holds
     * the deferral off). SETTLED claims count; open (OPEN or PENDING) ones count unless their
     * person's retirement date is reached on {@code today} and they are not bound by a statement. A hold
     * (the person's or the claim's own) leaves nothing out: it only takes the person's pool cuts.
     */
    public static boolean counts(Person p, Claim c, LocalDate today) {
        return !c.isDeferredOn(today) && (c.getStatus() == ClaimStatus.SETTLED
                || (c.getStatus().isOpen() && (c.isBound() || !leftOut(p, c, today))));
    }

    /**
     * Whether a claim counts toward claimed: as {@link #counts}.
     */
    public static boolean countsClaimed(Person p, Claim c, LocalDate today) {
        return !c.isDeferredOn(today) && (c.getStatus() == ClaimStatus.SETTLED
                || (c.getStatus().isOpen() && (c.isBound() || !p.retiredOn(today))));
    }

    /**
     * Whether an open claim is left out: its person is retired on {@code today}. A hold leaves nothing out.
     */
    private static boolean leftOut(Person p, Claim c, LocalDate today) {
        return p.retiredOn(today);
    }

    /**
     * What a claim's figures are worked out from: the sheet (its today and its dated settings), the
     * rates in force and the claim a correction corrects. The live book reads the store now; a book
     * for a past date reads the sheet as it stood then.
     */
    public interface Book {

        /** The sheet, its today the day the figures are taken on (null: no such sheet). */
        Sheet sheet();

        /** The grade's rate in force on the date. */
        java.util.Optional<Rate> rateInForce(String grade, LocalDate date);

        /**
         * The grade's rate a claim dated on the date, stamped {@code addedSeq} when added, is worked out
         * at: as {@link #rateInForce} but a forward-only rate applies only to claims added after it.
         */
        java.util.Optional<Rate> rateForClaim(String grade, LocalDate date, long addedSeq);

        /** The date a claim rounds by: its own, or for a correction that of the claim it corrects. */
        LocalDate roundingDate(Claim c);
    }

    /**
     * The grade's rate in force on the date on the sheet: its own, else (when it has none in force then)
     * its parent's for that grade and date, then its parent's parent's, up to three levels up; then, for a
     * cloned sheet, the sheet it was cloned from (its own, its parents', its source's, and so on).
     */
    public java.util.Optional<Rate> rateInForce(String sheetId, String grade, LocalDate date) {
        java.util.Optional<Rate> own = rates.findInForce(sheetId, grade, date);
        if (own.isPresent()) {
            return own;
        }
        for (String ancestor : parents.rateSources(sheetId)) {
            java.util.Optional<Rate> r = rates.findInForce(ancestor, grade, date);
            if (r.isPresent()) {
                return r;
            }
        }
        return java.util.Optional.empty();
    }

    /** As {@link #rateInForce(String, String, LocalDate)}, for a claim stamped {@code addedSeq}: see {@link Book#rateForClaim}. */
    public java.util.Optional<Rate> rateForClaim(String sheetId, String grade, LocalDate date, long addedSeq) {
        java.util.Optional<Rate> own = claimRate(sheetId, grade, date, addedSeq);
        if (own.isPresent()) {
            return own;
        }
        for (String ancestor : parents.rateSources(sheetId)) {
            java.util.Optional<Rate> r = claimRate(ancestor, grade, date, addedSeq);
            if (r.isPresent()) {
                return r;
            }
        }
        return java.util.Optional.empty();
    }

    private java.util.Optional<Rate> claimRate(String sheetId, String grade, LocalDate date, long addedSeq) {
        return net.officefloor.hq.app.rate.RateChoice.choose(sheetId, grade, date, addedSeq,
                rates.findBySheetIdAndGrade(sheetId, grade).stream()
                        .map(r -> net.officefloor.hq.app.rate.RateChoice.of(r, rateVersions)).toList());
    }

    /** The book as the store holds it now. */
    public Book live(String sheetId) {
        return new Book() {
            @Override
            public Sheet sheet() {
                return sheets.findById(sheetId).orElse(null);
            }

            @Override
            public java.util.Optional<Rate> rateInForce(String grade, LocalDate date) {
                return RollupService.this.rateInForce(sheetId, grade, date);
            }

            @Override
            public java.util.Optional<Rate> rateForClaim(String grade, LocalDate date, long addedSeq) {
                return RollupService.this.rateForClaim(sheetId, grade, date, addedSeq);
            }

            @Override
            public LocalDate roundingDate(Claim c) {
                return c.getCorrects() == null ? c.getDate()
                        : net.officefloor.hq.app.claim.ClaimService.roundingDate(c,
                                claims.findBySheetIdAndPersonId(c.getSheetId(), c.getPersonId()));
            }
        };
    }

    /**
     * The due a claim shows: its settled due (which froze any late charge in), else the due a statement
     * bound it to as it showed then, late charge and floor included (a PENDING claim too), else the greater
     * of the floor in force on its date and its rate figure, plus the late charge on that floored figure; a correction has neither
     * (null: n/a).
     * Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public BigDecimal due(String sheetId, Person person, Claim c) {
        return due(live(sheetId), person, c);
    }

    /** As above, from the book given. */
    public BigDecimal due(Book book, Person person, Claim c) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isBound()) {
            // A statement binds the due as shown: its late charge no longer follows the sheet's today.
            return c.getStatedDue();
        }
        // The floor is applied first, to the rate figure; the late charge is worked out on the floored figure.
        BigDecimal figure = floored(book, c, rateFigure(book, person, c));
        BigDecimal charge = lateCharge(book, person, c, figure);
        return figure == null || charge == null ? figure : figure.add(charge);
    }

    /**
     * A rate figure raised to the floor in force on the claim's date when below it
     * (a correction has no floor; null stays null). The floor is applied before the late charge.
     */
    private BigDecimal floored(Book book, Claim c, BigDecimal value) {
        if (value == null || c.isCorrection()) {
            return value;
        }
        Sheet sheet = book.sheet();
        BigDecimal floor = sheet == null ? null : sheet.floorOn(c.getDate());
        return floor != null && value.compareTo(floor) < 0 ? floor.setScale(2) : value;
    }

    /**
     * An overdue claim's late charge: for each full 30 days it is overdue, the late percent in force on that
     * boundary date (the due-by plus its grace days, see {@link #overdueFrom}, plus 30, 60, 90 ... days) of the figure plus the charges of the boundaries before it (compounding), rounded, the charges added up (an OPEN claim whose due-by — fixed when it was created — is before the sheet's
     * today), rounded to two decimals by the claim's rounding (see {@link #rounding}); null when there is none, as for a correction. It follows the
     * sheet's today; a statement binds it into the due it binds (see {@link #due}). Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public BigDecimal lateCharge(String sheetId, Person person, Claim c, BigDecimal figure) {
        return lateCharge(live(sheetId), person, c, figure);
    }

    private BigDecimal lateCharge(Book book, Person person, Claim c, BigDecimal figure) {
        if (figure == null || !c.getStatus().isOpen() || c.getSettledDue() != null) {
            return null;
        }
        // A deferred claim is not overdue, so carries no late charge until its date is reached.
        Sheet sheet = book.sheet();
        if (c.isDeferredOn(sheet == null ? null : sheet.getToday())) {
            return null;
        }
        return charge(book, person, c, figure);
    }

    /**
     * The figure a claim would show today as an OPEN claim bound by no statement: its rate figure at
     * today's rates and grades, raised to the floor, plus the late charge it would carry today on that (null: n/a). This
     * is the figure a re-settle freezes in. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public BigDecimal openDue(String sheetId, Person person, Claim c) {
        Book book = live(sheetId);
        BigDecimal figure = floored(book, c, rateFigure(book, person, c));
        BigDecimal charge = charge(book, person, c, figure);
        return figure == null || charge == null ? figure : figure.add(charge);
    }

    /** The late charge on this figure as the sheet's today makes it, whatever the claim's status. */
    private BigDecimal charge(Book book, Person person, Claim c, BigDecimal figure) {
        // A waived claim bears no late charge, whatever its overdue state.
        if (figure == null || c.isCorrection() || c.isWaived()) {
            return null;
        }
        Sheet sheet = book.sheet();
        if (sheet == null) {
            return null;
        }
        // For each full 30 days overdue, the late percent in force on that boundary date (the due-by,
        // plus any grace days, plus 30, 60, 90 ... days) of the figure plus the charges before it, rounded like the claim; a 0.00
        // percent adds nothing.
        LocalDate dueBy = overdueFrom(sheet, person, c);
        long periods = java.time.temporal.ChronoUnit.DAYS.between(dueBy, sheet.getToday()) / 30;
        RoundingMode mode = rounding(book, sheet, c);
        BigDecimal total = null;
        for (long k = 1; k <= periods; k++) {
            BigDecimal latePct = sheet.latePctOn(dueBy.plusDays(30 * k));
            if (latePct == null || latePct.signum() == 0) {
                continue;
            }
            // Compounding: each boundary charges on the figure plus the charges of the boundaries before it.
            BigDecimal base = total == null ? figure : figure.add(total);
            BigDecimal one = base.multiply(latePct).movePointLeft(2).setScale(2, mode);
            total = total == null ? one : total.add(one);
        }
        return total;
    }

    /**
     * A claim's rate figure: its amount at the rate in force on its date for its person's grade in force
     * on that date, rounded by the claim's rounding (see {@link #rounding}); no floor and no late charge
     * (the floor is applied before the late charge, see {@link #due}). Null (n/a)
     * when no rate is in force. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public BigDecimal rateFigure(String sheetId, Person person, Claim c) {
        return rateFigure(live(sheetId), person, c);
    }

    /** As above, from the book given. */
    public BigDecimal rateFigure(Book book, Person person, Claim c) {
        RoundingMode mode = rounding(book, book.sheet(), c);
        return book.rateForClaim(person.gradeOn(c.getDate()), c.getDate(), c.getAddedSeq())
                .map(Rate::getPct)
                .map(pct -> c.getAmount().multiply(pct).movePointLeft(2).setScale(2, mode))
                .orElse(null);
    }

    /**
     * How a claim's live figures round: by the sheet's rounding mode in force on the claim's date when
     * one is; else half up when the claim is dated before the sheet's policy date (the sheet's today
     * when none is set), else half to even. A correction rounds by the date of the claim it corrects,
     * not its own.
     */
    private RoundingMode rounding(Book book, Sheet sheet, Claim c) {
        if (sheet == null) {
            return RoundingMode.HALF_EVEN;
        }
        LocalDate date = book.roundingDate(c);
        RoundingMode set = sheet.roundingOn(date);
        if (set != null) {
            return set;
        }
        LocalDate policy = sheet.effectivePolicyDate();
        return policy != null && date.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }
}
