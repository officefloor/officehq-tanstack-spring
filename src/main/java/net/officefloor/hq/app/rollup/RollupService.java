package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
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
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.pool.PoolViews;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's figures — each person's claimed and due-total, and the sheet's totals — as they stand.
 * A change takes a {@link #snapshot} before it alters anything and calls {@link #recordChanges}
 * after its own audit lines, which audits a ROLLUP line per person whose figures moved and a TOTALS
 * line when the sheet's totals moved.
 *
 * Reads the repositories directly so any service, including the sheet's own, can use it.
 */
@Service
public class RollupService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    /** A person's figures; {@code due} is null when n/a; {@code overdue} is the due (with late
     *  charges) of their counting claims that are overdue; {@code aliases} the other names they
     *  are found by; {@code settledTotal} and {@code openTotal} the figures of their counting
     *  claims (their own part, and their parts of claims shared with them) that are SETTLED
     *  (corrections included) and OPEN or PENDING; {@code cutTotal} their cut total (0.00 for none). */
    public record Figures(String name, BigDecimal claimed, BigDecimal due, BigDecimal overdue,
            List<String> aliases, BigDecimal settled, int overdueCount, BigDecimal settledTotal,
            BigDecimal openTotal, BigDecimal cutTotal) {

        /** The person's score: their settled figure (SETTLED claims that correct nothing) divided by 100, minus 5 for every overdue
         *  claim of theirs that counts, rounded half to even to a whole number. */
        public BigDecimal score() {
            return settled.subtract(BigDecimal.valueOf(5L * overdueCount).multiply(BigDecimal.valueOf(100)))
                    .divide(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_EVEN);
        }

        boolean sameAs(Figures other) {
            return other != null && claimed.compareTo(other.claimed) == 0
                    && (due == null ? other.due == null : other.due != null && due.compareTo(other.due) == 0)
                    && overdue.compareTo(other.overdue) == 0;
        }
    }

    /** Every person's figures (in the order they were added) and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, BigDecimal claimedTotal, BigDecimal dueTotal,
            BigDecimal overdueTotal, Map<String, BigDecimal> gradeDue, Map<ClaimStatus, Integer> statusCounts) {

        public Snapshot(Map<Long, Figures> people, BigDecimal claimedTotal, BigDecimal dueTotal,
                BigDecimal overdueTotal) {
            this(people, claimedTotal, dueTotal, overdueTotal, Map.of(), Map.of());
        }
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final net.officefloor.hq.app.rate.RateChain chain;
    private final SheetRepository sheets;
    private final Audit audit;
    private final ClaimLogRepository log;
    private final net.officefloor.hq.app.history.HistoryService history;
    /** The pools' views, for each person's cut total (looked up when used: the pools rely on the sheets, which rely on this). */
    private final ObjectProvider<PoolViews> poolViews;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
            SheetRepository sheets, Audit audit, ClaimLogRepository log, net.officefloor.hq.app.rate.RateChain chain,
            net.officefloor.hq.app.history.HistoryService history, ObjectProvider<PoolViews> poolViews) {
        this.poolViews = poolViews;
        this.history = history;
        this.chain = chain;
        this.log = log;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's figures as they stand now. */
    @Transactional(readOnly = true)
    public Snapshot snapshot(String sheetId) {
        return snapshot(sheets.findById(sheetId), chain.of(sheetId),
                claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId),
                people.findBySheetIdOrderByPositionAscIdAsc(sheetId),
                poolViews.getObject().cutTotals(sheetId, null));
    }

    /** The due of each of the sheet's claims that counts now (see {@link Person#counts}) and has a
     *  figure, by claim id: its figure plus any late charge, raised to the floor, as its person's
     *  due-total takes it (the whole claim, before any holders' parts). */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> claimDues(String sheetId) {
        Optional<Sheet> sheet = sheets.findById(sheetId);
        LocalDate today = sheet.map(Sheet::getToday).orElse(null);
        List<List<Rate>> sheetRates = chain.of(sheetId);
        List<Claim> all = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        Map<Long, Person> peopleById = new java.util.HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            peopleById.put(p.getId(), p);
        }
        Map<Long, BigDecimal> dues = new java.util.HashMap<>();
        for (Claim c : all) {
            Person p = peopleById.get(c.getPersonId());
            if (p == null || c.isDeferredOn(today) || !p.counts(c, today)) {
                continue;
            }
            String grade = p.gradeOn(c.getDate());
            BigDecimal figure = figure(c, net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, grade, c),
                    rounding(sheet, c, all));
            if (figure != null) {
                dues.put(c.getId(), dueOf(sheet, c, grade, figure));
            }
        }
        return dues;
    }

    /** The sheet's figures as they stood at the end of {@code day}: its people, claims, settings and
     *  rates as they stood then (see {@link HistoryService}), the day standing in for its today. The
     *  sheets above it are as they are linked now, each one's rates as of the day. A sheet with
     *  nothing recorded by then has no people. */
    @Transactional(readOnly = true)
    public Snapshot snapshotAsOf(String sheetId, LocalDate day) {
        Sheet sheet = history.sheetAsOf(sheetId, day);
        if (sheet == null) {
            return new Snapshot(new LinkedHashMap<>(), ZERO, ZERO, ZERO);
        }
        List<List<Rate>> ratesThen = new ArrayList<>();
        ratesThen.add(List.copyOf(history.asOf(sheetId, Rate.class, day).values()));
        for (String ancestor : chain.ancestors(sheetId)) {
            ratesThen.add(List.copyOf(history.asOf(ancestor, Rate.class, day).values()));
        }
        List<Claim> claimsThen = new ArrayList<>(history.asOf(sheetId, Claim.class, day).values());
        claimsThen.sort(java.util.Comparator.comparing(Claim::getListSeq,
                java.util.Comparator.nullsLast(java.util.Comparator.<Long>reverseOrder()))
                .thenComparing(Claim::getId, java.util.Comparator.nullsLast(java.util.Comparator.<Long>reverseOrder())));
        List<Person> peopleThen = new ArrayList<>(history.asOf(sheetId, Person.class, day).values());
        peopleThen.sort(Person.LIST_ORDER);
        return snapshot(Optional.of(sheet), ratesThen, claimsThen, peopleThen,
                poolViews.getObject().cutTotals(sheetId, day));
    }

    /** The figures of a sheet ({@code sheet}, whose today the figures are taken on) from its rate
     *  chain, its claims (newest first), its people (in list order) and their cut totals (by id). */
    private static Snapshot snapshot(Optional<Sheet> sheet, List<List<Rate>> sheetRates, List<Claim> all,
            List<Person> sheetPeople, Map<Long, BigDecimal> cutTotals) {
        LocalDate today = sheet.map(Sheet::getToday).orElse(null);
        Map<Long, List<Claim>> byPerson = new LinkedHashMap<>();
        for (Claim c : all) {
            byPerson.computeIfAbsent(c.getPersonId(), k -> new ArrayList<>()).add(c);
        }
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = ZERO;
        List<BigDecimal> dueFigures = new ArrayList<>();
        List<BigDecimal> overdueFigures = new ArrayList<>();
        // Per grade (in force on the sheet's today), the due-totals of the people not retired on it
        // (n/a adds nothing); per status, the count of the sheet's claims in it.
        Map<String, BigDecimal> gradeDue = new LinkedHashMap<>();
        Map<ClaimStatus, Integer> statusCounts = new java.util.EnumMap<>(ClaimStatus.class);
        for (Claim c : all) {
            if (c.getStatus() != null) {
                statusCounts.merge(c.getStatus(), 1, Integer::sum);
            }
        }
        // The parts of shared claims their holders hold: each holder's part of the due of a claim that
        // counts for its own person, and of a SETTLED one that corrects nothing (the score's figure).
        Map<Long, BigDecimal> heldDue = new java.util.HashMap<>();
        Map<Long, BigDecimal> heldSettled = new java.util.HashMap<>();
        Map<Long, BigDecimal> heldSettledAll = new java.util.HashMap<>();
        Map<Long, BigDecimal> heldOpen = new java.util.HashMap<>();
        Map<Claim, Map<Long, BigDecimal>> partsOf = new java.util.IdentityHashMap<>();
        Map<Long, Person> peopleById = new java.util.HashMap<>();
        for (Person p : sheetPeople) {
            peopleById.put(p.getId(), p);
        }
        for (Person p : sheetPeople) {
            for (Claim c : byPerson.getOrDefault(p.getId(), List.of())) {
                if (c.getShareList().isEmpty() || c.isDeferredOn(today) || !p.counts(c, today)) {
                    continue;
                }
                BigDecimal figure = figure(c, net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, p.gradeOn(c.getDate()), c),
                        rounding(sheet, c, all));
                if (figure == null) {
                    continue;
                }
                BigDecimal withLate = dueOf(sheet, c, p.gradeOn(c.getDate()), figure);
                Map<Long, BigDecimal> parts = c.parts(withLate, holderRate(sheetRates, peopleById, c),
                        rounding(sheet, c, all));
                partsOf.put(c, parts);
                for (Map.Entry<Long, BigDecimal> h : parts.entrySet()) {
                    BigDecimal part = h.getValue();
                    if (part == null) {
                        continue;
                    }
                    heldDue.merge(h.getKey(), part, BigDecimal::add);
                    if (c.getStatus() == ClaimStatus.SETTLED) {
                        heldSettledAll.merge(h.getKey(), part, BigDecimal::add);
                    } else if (c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING) {
                        heldOpen.merge(h.getKey(), part, BigDecimal::add);
                    }
                    if (c.getStatus() == ClaimStatus.SETTLED && c.getCorrects() == null) {
                        heldSettled.merge(h.getKey(), part, BigDecimal::add);
                    }
                }
            }
        }
        for (Person p : sheetPeople) {
            Optional<Rate> rate = today == null ? Optional.empty() : inForce(sheetRates, p.gradeOn(today), today);
            BigDecimal claimed = ZERO;
            BigDecimal due = ZERO;
            BigDecimal overdue = ZERO;
            BigDecimal settled = ZERO;
            BigDecimal settledAll = ZERO;
            BigDecimal open = ZERO;
            int overdueCount = 0;
            boolean anyFigure = false;
            // The date of the person's latest claim that counts: their cap is the one in force then.
            LocalDate latest = null;
            for (Claim c : byPerson.getOrDefault(p.getId(), List.of())) {
                if (c.isDeferredOn(today)) {
                    continue;
                }
                // A held claim stays in claimed; only its due leaves the totals while held. A
                // correction (a claim that corrects another) is left out of claimed; its due still counts.
                if (c.getCorrects() == null && p.countsInClaimed(c, today)) {
                    claimed = claimed.add(c.getAmount());
                }
                if (!p.counts(c, today)) {
                    continue;
                }
                if (c.getDate() != null && (latest == null || c.getDate().isAfter(latest))) {
                    latest = c.getDate();
                }
                BigDecimal figure = figure(c, net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, p.gradeOn(c.getDate()), c),
                        rounding(sheet, c, all));
                if (figure != null) {
                    BigDecimal withLate = dueOf(sheet, c, p.gradeOn(c.getDate()), figure);
                    // A shared claim's own person counts its due less its holders' parts.
                    BigDecimal own = Claim.ownPart(withLate, partsOf.getOrDefault(c, Map.of()));
                    due = due.add(own);
                    anyFigure = true;
                    if (c.getStatus() == ClaimStatus.SETTLED) {
                        settledAll = settledAll.add(own);
                    } else if (c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING) {
                        open = open.add(own);
                    }
                    // The score's settled figure leaves out corrections.
                    if (c.getStatus() == ClaimStatus.SETTLED && c.getCorrects() == null) {
                        settled = settled.add(own);
                    }
                    if (isOverdue(sheet, c, p.gradeOn(c.getDate()), today)) {
                        overdue = overdue.add(withLate);
                    }
                }
                if (isOverdue(sheet, c, p.gradeOn(c.getDate()), today)) {
                    overdueCount++;
                }
            }
            if (heldDue.containsKey(p.getId())) {
                due = due.add(heldDue.get(p.getId()));
                anyFigure = true;
            }
            settled = settled.add(heldSettled.getOrDefault(p.getId(), ZERO));
            settledAll = settledAll.add(heldSettledAll.getOrDefault(p.getId(), ZERO));
            open = open.add(heldOpen.getOrDefault(p.getId(), ZERO));
            BigDecimal cut = cutTotals.getOrDefault(p.getId(), ZERO);
            // The due-total is held to the cap in force on the date of the person's latest claim that
            // counts, less their cut total; n/a is not capped.
            BigDecimal personDue = rate.isEmpty() && !anyFigure ? null : capped(sheet, due, cutTotals.get(p.getId()), latest);
            figures.put(p.getId(), new Figures(p.getName(), claimed.setScale(2), personDue,
                    overdue.setScale(2), p.getAliases(), settled, overdueCount, settledAll.setScale(2),
                    open.setScale(2), cut.setScale(2)));
            overdueFigures.add(overdue);
            claimedTotal = claimedTotal.add(claimed);
            if (personDue != null) {
                dueFigures.add(personDue);
                if (!p.isRetired()) {
                    gradeDue.merge(p.gradeOn(today), personDue, BigDecimal::add);
                }
            }
        }
        return new Snapshot(figures, claimedTotal.setScale(2), trimmedSum(dueFigures).setScale(2),
                trimmedSum(overdueFigures).setScale(2), gradeDue, statusCounts);
    }

    /** The sheet's total of the people's figures: with three or more figures, the single highest
     *  and the single lowest are left out. */
    public static BigDecimal trimmedSum(List<BigDecimal> figures) {
        BigDecimal sum = figures.stream().reduce(ZERO, BigDecimal::add);
        if (figures.size() < 3) {
            return sum;
        }
        BigDecimal max = figures.stream().max(BigDecimal::compareTo).orElseThrow();
        BigDecimal min = figures.stream().min(BigDecimal::compareTo).orElseThrow();
        return sum.subtract(max).subtract(min);
    }

    /** The due-total of a date range (inclusive): the figures of the counting claims dated in it,
     *  each as it counts in its person's due-total; a claim with no figure adds nothing. */
    @Transactional(readOnly = true)
    public BigDecimal dueBetween(String sheetId, LocalDate from, LocalDate to) {
        return dueByPersonBetween(sheetId, from, to).values().stream().reduce(ZERO, BigDecimal::add);
    }

    /** Each person's due-total for a date range (inclusive), for every person on the sheet (in the
     *  order they were added): the figures of their claims whose due-by falls in it that counted at the end of
     *  the range's last day — by the status each then had, as its status log records it — each
     *  figure as it counts in their due-total now; a claim with no figure adds nothing, and no
     *  claims sum to 0.00. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> dueByPersonBetween(String sheetId, LocalDate from, LocalDate to) {
        List<List<Rate>> sheetRates = chain.of(sheetId);
        Optional<Sheet> sheet = sheets.findById(sheetId);
        LocalDate today = sheet.map(Sheet::getToday).orElse(null);
        Map<Long, Person> byId = new LinkedHashMap<>();
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
            totals.put(p.getId(), ZERO);
        }
        List<Claim> all = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = new java.util.HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            logs.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        for (Claim c : all) {
            Person p = byId.get(c.getPersonId());
            if (p == null || c.isDeferredOn(today) || c.getDueBy().isBefore(from) || c.getDueBy().isAfter(to)
                    || !countsAsOf(p, c, statusAsOf(c, logs.getOrDefault(c.getId(), List.of()), to), today)) {
                continue;
            }
            BigDecimal figure = figure(c, net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, p.gradeOn(c.getDate()), c),
                    rounding(sheet, c, all));
            if (figure != null) {
                totals.merge(p.getId(), dueOf(sheet, c, p.gradeOn(c.getDate()), figure), BigDecimal::add);
            }
        }
        totals.replaceAll((id, t) -> t.setScale(2));
        return totals;
    }

    /** Each person's carried figure for a period running {@code from}..{@code to} (inclusive), for
     *  every person on the sheet (in the order they were added): the figures of their claims whose
     *  due-by falls in a period ending before this one starts ({@code periodEndOf} gives the to-date
     *  of the period a day falls in, if any), that were still OPEN or PENDING at the end of {@code to}
     *  by their status log, and that counted then — each figure as it counts in their due-total now;
     *  no such claims sum to 0.00. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> carriedByPerson(String sheetId, LocalDate from, LocalDate to,
            java.util.function.Function<LocalDate, Optional<LocalDate>> periodEndOf) {
        List<List<Rate>> sheetRates = chain.of(sheetId);
        Optional<Sheet> sheet = sheets.findById(sheetId);
        LocalDate today = sheet.map(Sheet::getToday).orElse(null);
        Map<Long, Person> byId = new LinkedHashMap<>();
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
            totals.put(p.getId(), ZERO);
        }
        List<Claim> all = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = new java.util.HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            logs.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        for (Claim c : all) {
            Person p = byId.get(c.getPersonId());
            if (p == null || c.isDeferredOn(today) || c.getDueBy() == null) {
                continue;
            }
            Optional<LocalDate> ownEnd = periodEndOf.apply(c.getDueBy());
            if (ownEnd.isEmpty() || !ownEnd.get().isBefore(from)) {
                continue;
            }
            ClaimStatus status = statusAsOf(c, logs.getOrDefault(c.getId(), List.of()), to);
            if (status == null || !status.isOpen() || !countsAsOf(p, c, status, today)) {
                continue;
            }
            BigDecimal figure = figure(c, net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, p.gradeOn(c.getDate()), c),
                    rounding(sheet, c, all));
            if (figure != null) {
                totals.merge(p.getId(), dueOf(sheet, c, p.gradeOn(c.getDate()), figure), BigDecimal::add);
            }
        }
        totals.replaceAll((id, t) -> t.setScale(2));
        return totals;
    }

    /** Audit how the sheet's figures moved since {@code before}: a ROLLUP line per person whose
     *  figures changed (a new person counts as changed), then a TOTALS line if the totals changed. */
    @Transactional(readOnly = true)
    public void recordChanges(String sheetId, String user, Snapshot before) {
        claims.flush();
        Snapshot after = snapshot(sheetId);
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            if (now.sameAs(before.people().get(e.getKey()))) {
                continue;
            }
            audit.recordOnCommit("ROLLUP sheet=" + sheetId + " by=" + user + " person=" + now.name()
                    + " claimed=" + now.claimed().toPlainString()
                    + " due-total=" + (now.due() == null ? "n/a" : now.due().toPlainString())
                    + " overdue-total=" + now.overdue().toPlainString());
        }
        if (after.claimedTotal().compareTo(before.claimedTotal()) != 0
                || after.dueTotal().compareTo(before.dueTotal()) != 0
                || after.overdueTotal().compareTo(before.overdueTotal()) != 0) {
            audit.recordOnCommit("TOTALS sheet=" + sheetId + " by=" + user
                    + " claimed-total=" + after.claimedTotal().toPlainString()
                    + " due-total=" + after.dueTotal().toPlainString()
                    + " overdue-total=" + after.overdueTotal().toPlainString());
        }
        recordAlerts(sheetId, user, before, after);
    }

    /** Audit an ALERT line (in list order) for each person whose due-total went from at or below
     *  the sheet's alert threshold (or none) to above it; nothing when the threshold is off. A
     *  person already above it is not alerted again until they have been at or below it. */
    private void recordAlerts(String sheetId, String user, Snapshot before, Snapshot after) {
        BigDecimal threshold = sheets.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
        if (threshold == null) {
            return;
        }
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            BigDecimal now = e.getValue().due();
            if (now == null || now.compareTo(threshold) <= 0) {
                continue;
            }
            Figures was = before == null ? null : before.people().get(e.getKey());
            if (was != null && was.due() != null && was.due().compareTo(threshold) > 0) {
                continue;
            }
            audit.recordOnCommit("ALERT sheet=" + sheetId + " by=" + user + " name=" + e.getValue().name()
                    + " due-total=" + now.toPlainString());
        }
    }

    /** Audit the sheet's figures as they stand, whether or not they moved: a ROLLUP line for every
     *  person (in list order), then the TOTALS line. */
    @Transactional(readOnly = true)
    public void recordAll(String sheetId, String user) {
        claims.flush();
        Snapshot now = snapshot(sheetId);
        for (Figures f : now.people().values()) {
            audit.recordOnCommit("ROLLUP sheet=" + sheetId + " by=" + user + " person=" + f.name()
                    + " claimed=" + f.claimed().toPlainString()
                    + " due-total=" + (f.due() == null ? "n/a" : f.due().toPlainString())
                    + " overdue-total=" + f.overdue().toPlainString());
        }
        audit.recordOnCommit("TOTALS sheet=" + sheetId + " by=" + user
                + " claimed-total=" + now.claimedTotal().toPlainString()
                + " due-total=" + now.dueTotal().toPlainString()
                + " overdue-total=" + now.overdueTotal().toPlainString());
        recordAlerts(sheetId, user, null, now);
    }

    /** How a claim's live figures round: by the sheet's policy date and the day the claim rounds by
     *  (a correction's is the date of the claim it corrects, found among {@code claims}). */
    public static RoundingMode rounding(Optional<Sheet> sheet, Claim c, Collection<Claim> claims) {
        return sheet.map(s -> s.roundingOn(roundingDay(c, claims))).orElse(RoundingMode.HALF_EVEN);
    }

    /** The day a claim rounds by: a correction's is the date of its person's claim with the number
     *  it corrects; any other claim's its own date. */
    public static LocalDate roundingDay(Claim c, Collection<Claim> claims) {
        return c.roundingDay(number -> claims.stream()
                .filter(o -> Objects.equals(o.getPersonId(), c.getPersonId()) && Objects.equals(o.getNumber(), number))
                .map(Claim::getDate)
                .findFirst());
    }

    /** The status a claim had at the end of {@code day}, by its status log (oldest first): the last
     *  line on or before the day; null when the claim was added after it. A claim with no log is
     *  taken at its status now. */
    private static ClaimStatus statusAsOf(Claim c, List<ClaimLogEntry> lines, LocalDate day) {
        if (lines.isEmpty()) {
            return c.getStatus();
        }
        ClaimStatus status = null;
        for (ClaimLogEntry e : lines) {
            if (!e.getChangedOn().isAfter(day)) {
                status = e.getStatus();
            }
        }
        return status;
    }

    /** Whether a person's claim counts, taken at {@code status}: as {@link Person#counts}, by that
     *  status (OPEN, PENDING and SETTLED do, except a claim open then and now, not bound by a
     *  statement, whose person's retirement date is reached on the sheet's {@code today}; a hold
     *  takes nothing out). */
    private static boolean countsAsOf(Person p, Claim c, ClaimStatus status, LocalDate today) {
        if (status == null || !status.counts()) {
            return false;
        }
        // A retirement leaves out, as the live rules say, a claim that is open now and not bound by
        // a statement: one since settled or voided is no longer left out.
        boolean bound = c.isStated();
        return !(status.isOpen() && c.getStatus().isOpen() && !bound && p.leavesOut(c, today));
    }

    /** Whether a claim is overdue: open (OPEN or PENDING) with its due-by (plus the grace of its
     *  grade on its date) before the sheet's today. */
    private static boolean isOverdue(Optional<Sheet> sheet, Claim c, String grade, LocalDate today) {
        if (today == null || !c.getStatus().isOpen() || c.getDueBy() == null) {
            return false;
        }
        LocalDate from = sheet.map(s -> s.lateFrom(c, grade)).orElse(c.getDueBy());
        return from.isBefore(today);
    }

    private static BigDecimal capped(Optional<Sheet> sheet, BigDecimal sum, BigDecimal cutTotal, LocalDate day) {
        return sheet.map(s -> s.capped(sum, cutTotal, day)).orElse(sum);
    }

    /** A claim's due from its figure: a settled claim's frozen figure, else the figure plus its late
     *  charge, raised last to the floor in force on its date (see {@link Sheet#dueOf}). */
    private static BigDecimal dueOf(Optional<Sheet> sheet, Claim c, String grade, BigDecimal figure) {
        if (sheet.isPresent()) {
            return sheet.get().dueOf(c, grade, figure);
        }
        if (c.getSettledDue() != null || c.isCorrection() || figure.compareTo(Sheet.START_FLOOR) >= 0) {
            return figure;
        }
        return Sheet.START_FLOOR.setScale(2);
    }

    /** The rate of each holder of a claim, by person id: their own grade's on the claim's date, as
     *  it applies to the claim; none for a person not on the sheet. */
    public static java.util.function.Function<Long, Optional<Rate>> holderRate(List<List<Rate>> sheetRates,
            Map<Long, Person> peopleById, Claim c) {
        return id -> {
            Person holder = peopleById.get(id);
            return holder == null ? Optional.empty()
                    : net.officefloor.hq.app.rate.RateChain.forClaim(sheetRates, holder.gradeOn(c.getDate()), c);
        };
    }

    private static Optional<Rate> inForce(List<List<Rate>> sheetRates, String grade, LocalDate day) {
        return net.officefloor.hq.app.rate.RateChain.inForce(sheetRates, grade, day);
    }

    /** A counting claim's figure in its person's due-total: a settled claim's frozen figure, else the
     *  figure its person's last statement bound it to, else (live: not settled, or settled with no figure) its amount at the grade's rate in force on
     *  the claim's date (before late charge and floor); null when it has none. */
    private static BigDecimal figure(Claim c, Optional<Rate> rate, RoundingMode rounding) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isStated()) {
            return c.getStatedDue();
        }
        return rate.map(r -> r.dueOn(c.getAmount(), rounding)).orElse(null);
    }
}
