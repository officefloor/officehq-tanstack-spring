package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLog;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolCuts;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's figures as the screen shows them — each person's claimed and due-total, and the
 * sheet's claimed-total and due-total — and the audit of how a change moved them. A change takes a
 * {@link #snapshot} before it alters anything and calls {@link #recordMoves} after its own audit
 * line: one ROLLUP line per person whose figures (claimed, due-total or overdue-total) moved (in the order they were added), then a
 * TOTALS line when the sheet's totals moved.
 */
@Service
public class RollupService {

    /** A person's figures: claimed, due-total (null: n/a), and overdue-total (the dues of their
     *  counted OPEN or PENDING claims past their due-by on the sheet's today; no cap). */
    public record Figures(String name, BigDecimal claimed, BigDecimal dueTotal, BigDecimal overdueTotal,
            BigDecimal settledTotal, int overdueCount, BigDecimal scoreSettled) {

        /** The person's score: their scored settled figures (SETTLED claims that correct nothing)
         *  divided by 100, minus 5 for every overdue claim
         *  of theirs that counts, rounded half to even to a whole number. */
        public BigDecimal score() {
            return scoreSettled.movePointLeft(2).subtract(BigDecimal.valueOf(5L * overdueCount))
                    .setScale(0, RoundingMode.HALF_EVEN);
        }
    }

    /** Every person's figures by id, in the order they were added. */
    public record Snapshot(Map<Long, Figures> people) {

        BigDecimal claimedTotal() {
            return people.values().stream().map(Figures::claimed).reduce(ZERO, BigDecimal::add);
        }

        /** The due-totals added up (n/a skipped), trimmed (see {@link #trimmedSum}). */
        BigDecimal dueTotal() {
            return trimmedSum(people.values().stream().map(Figures::dueTotal).filter(Objects::nonNull).toList());
        }

        /** The overdue-totals added up, trimmed (see {@link #trimmedSum}). */
        BigDecimal overdueTotal() {
            return trimmedSum(people.values().stream().map(Figures::overdueTotal).toList());
        }
    }

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    /** The people's figures added up, leaving out the single highest and the single lowest when
     *  there are three or more. */
    static BigDecimal trimmedSum(List<BigDecimal> figures) {
        BigDecimal sum = figures.stream().reduce(ZERO, BigDecimal::add);
        if (figures.size() < 3) {
            return sum;
        }
        BigDecimal max = figures.stream().max(BigDecimal::compareTo).orElseThrow();
        BigDecimal min = figures.stream().min(BigDecimal::compareTo).orElseThrow();
        return sum.subtract(max).subtract(min);
    }

    private final SheetRepository sheets;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateChain rates;
    private final Audit audit;
    private final ClaimLogRepository logs;
    private final ClaimShareRepository shares;
    private final PoolCuts poolCuts;

    public RollupService(SheetRepository sheets, PersonRepository people, ClaimRepository claims,
            RateChain rates, Audit audit, ClaimLogRepository logs, ClaimShareRepository shares, PoolCuts poolCuts) {
        this.poolCuts = poolCuts;
        this.shares = shares;
        this.logs = logs;
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.audit = audit;
    }

    /** The sheet's figures as the store holds them now (within the caller's transaction). */
    @Transactional
    public Snapshot snapshot(String sheetId) {
        Map<Long, Figures> figures = new LinkedHashMap<>();
        Optional<Sheet> sheet = sheets.findById(sheetId);
        Optional<LocalDate> today = sheet.map(Sheet::getToday);
        List<Rate> sheetRates = rates.ratesFor(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        // Each counted claim's holders: their parts (see ClaimShare#partAt; of the frozen due once
        // settled) count in their due-, settled- and open-totals instead of the claim's own person's.
        Map<Long, List<ClaimShare>> sharesByClaim = new java.util.HashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            sharesByClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        Map<Long, BigDecimal> heldDue = new java.util.HashMap<>();
        Map<Long, BigDecimal> heldSettled = new java.util.HashMap<>();
        List<Person> sheetPeople = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, Person> peopleById = new java.util.HashMap<>();
        sheetPeople.forEach(p -> peopleById.put(p.getId(), p));
        record Own(Person person, BigDecimal claimed, BigDecimal due, BigDecimal overdue, BigDecimal settled,
                BigDecimal scoreSettled, int overdueCount, boolean anyFigure, LocalDate capDate) {}
        List<Own> owns = new ArrayList<>();
        for (Person person : sheetPeople) {
            BigDecimal claimed = ZERO;
            BigDecimal due = ZERO;
            BigDecimal overdue = ZERO;
            BigDecimal settled = ZERO;
            BigDecimal scoreSettled = ZERO;
            int overdueCount = 0;
            boolean anyFigure = false;
            // The date of the person's latest claim that counts: the cap in force on it is theirs.
            LocalDate capDate = null;
            for (Claim claim : sheetClaims) {
                if (!claim.getPersonId().equals(person.getId()) || !person.countsClaimed(claim, today.orElse(null))
                        || claim.isDeferredOn(today.orElse(null))) {
                    continue;
                }
                // A correction (a claim that corrects another) counts toward due-total, not claimed.
                if (claim.getCorrects() == null) {
                    claimed = claimed.add(claim.getAmount());
                }
                // A held claim counts in every total, as any other claim.
                if (!person.countsLive(claim, today.orElse(null))) {
                    continue;
                }
                if (claim.getStatus().counts() && (capDate == null || claim.getDate().isAfter(capDate))) {
                    capDate = claim.getDate();
                }
                BigDecimal figure = due(sheet.orElse(null), sheetRates, person.gradeOn(claim.getDate()), claim,
                        rounding(sheet.orElse(null), claim, sheetClaims));
                LocalDate lateFrom = sheet.map(sh -> sh.lateFrom(person.gradeOn(claim.getDate()), claim.getDate(),
                        claim.getDueBy())).orElse(claim.getDueBy());
                boolean late = claim.getStatus().isOpen() && lateFrom != null && today.isPresent()
                        && today.get() != null && lateFrom.isBefore(today.get());
                if (late) {
                    overdueCount++;
                }
                if (figure != null) {
                    anyFigure = true;
                    // The claim's own person keeps its due less its holders' parts.
                    BigDecimal kept = figure;
                    if (claim.getStatus().counts()) {
                        for (ClaimShare s : sharesByClaim.getOrDefault(claim.getId(), List.of())) {
                            // A settled claim keeps its parts as frozen: of its frozen due. Otherwise
                            // each holder's part is at the rate of their own grade on the claim's date.
                            BigDecimal part;
                            if (claim.getSettledDue() != null) {
                                part = s.partOf(figure);
                            } else {
                                Person holder = peopleById.get(s.getPersonId());
                                BigDecimal pct = holder == null ? null
                                        : rateOn(sheetRates, holder.gradeOn(claim.getDate()), claim.getDate(),
                                                claim.getAddedSeq());
                                part = s.partAt(claim.getAmount(), pct, rounding(sheet.orElse(null), claim, sheetClaims));
                                if (pct == null) {
                                    continue;
                                }
                            }
                            kept = kept.subtract(part);
                            heldDue.merge(s.getPersonId(), part, BigDecimal::add);
                            if (claim.getStatus() == ClaimStatus.SETTLED) {
                                heldSettled.merge(s.getPersonId(), part, BigDecimal::add);
                            }
                        }
                    }
                    due = due.add(kept);
                    if (late) {
                        overdue = overdue.add(figure);
                    }
                    if (claim.getStatus() == ClaimStatus.SETTLED) {
                        settled = settled.add(kept);
                        // The score leaves out corrections.
                        if (claim.getCorrects() == null) {
                            scoreSettled = scoreSettled.add(figure);
                        }
                    }
                }
            }
            owns.add(new Own(person, claimed, due, overdue, settled, scoreSettled, overdueCount, anyFigure, capDate));
        }
        // Each person's cut total: the cap covers it along with their due-total.
        Map<Long, BigDecimal> cutTotals = sheet.map(poolCuts::cutTotals).orElse(Map.of());
        for (Own own : owns) {
            Person person = own.person();
            BigDecimal held = heldDue.get(person.getId());
            BigDecimal due = held == null ? own.due() : own.due().add(held);
            BigDecimal settled = own.settled().add(heldSettled.getOrDefault(person.getId(), ZERO));
            // n/a when no counted claim has a figure (nor a part of one they hold) and the grade in
            // force today has no rate today.
            boolean rateToday = today.map(d -> rateOn(sheetRates, person.gradeOn(d), d) != null).orElse(false);
            // The due-total is at most the sheet's cap less their cut total (n/a is not capped).
            BigDecimal dueTotal = own.anyFigure() || held != null || rateToday ? due.setScale(2) : null;
            figures.put(person.getId(), new Figures(person.getName(), own.claimed().setScale(2),
                    sheet.map(sh -> sh.capped(dueTotal, cutTotals.get(person.getId()), own.capDate())).orElse(dueTotal), own.overdue().setScale(2),
                    settled.setScale(2), own.overdueCount(), own.scoreSettled().setScale(2)));
        }
        return new Snapshot(figures);
    }

    /** Every person's due-total for from..to (both inclusive): the due now of their claims due by a day in
     *  it that counted at the end of its last day (by the status the claim's log records as of then;
     *  a claim with no log line by then does not count), each at its figure (a claim with no figure
     *  skipped), leaving out a deferred or held claim as the live rules do; by person id, everyone
     *  on the sheet. */
    @Transactional
    public Map<Long, BigDecimal> dueBetweenByPerson(String sheetId, LocalDate from, LocalDate to) {
        List<Rate> sheetRates = rates.ratesFor(sheetId);
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        Map<Long, Person> byId = new LinkedHashMap<>();
        Map<Long, BigDecimal> dues = new LinkedHashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(person.getId(), person);
            dues.put(person.getId(), ZERO);
        }
        // Each claim's status at the end of the last day: its last log line made on or before it.
        Map<Long, ClaimStatus> asOfEnd = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getChangedOn().isAfter(to)) {
                asOfEnd.put(l.getClaimId(), l.getStatus());
            }
        }
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        for (Claim claim : sheetClaims) {
            Person person = byId.get(claim.getPersonId());
            ClaimStatus atEnd = asOfEnd.get(claim.getId());
            if (person == null || atEnd == null || !atEnd.counts() || claim.getDueBy().isBefore(from)
                    || claim.getDueBy().isAfter(to) || person.isHeld(claim, sheet == null ? null : sheet.getToday())
                    || (sheet != null && claim.isDeferredOn(sheet.getToday()))) {
                continue;
            }
            BigDecimal figure = due(sheet, sheetRates, person.gradeOn(claim.getDate()), claim,
                    rounding(sheet, claim, sheetClaims));
            if (figure != null) {
                dues.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        dues.replaceAll((id, due) -> due.setScale(2));
        return dues;
    }

    /** Every person's carried figure for a period ending {@code to}: the due now of their claims that
     *  count, belong to an earlier period ({@code earlier} holds for their due-by), and were still
     *  OPEN or PENDING at the end of {@code to} (by the status the claim's log records as of then),
     *  each at its figure (a claim with no figure skipped), leaving out a deferred or held claim as
     *  the live rules do; by person id, everyone on the sheet. */
    @Transactional
    public Map<Long, BigDecimal> carriedByPerson(String sheetId, LocalDate to,
            java.util.function.Predicate<LocalDate> earlier) {
        List<Rate> sheetRates = rates.ratesFor(sheetId);
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        Map<Long, Person> byId = new LinkedHashMap<>();
        Map<Long, BigDecimal> carried = new LinkedHashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(person.getId(), person);
            carried.put(person.getId(), ZERO);
        }
        Map<Long, ClaimStatus> asOfEnd = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!l.getChangedOn().isAfter(to)) {
                asOfEnd.put(l.getClaimId(), l.getStatus());
            }
        }
        LocalDate today = sheet == null ? null : sheet.getToday();
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        for (Claim claim : sheetClaims) {
            Person person = byId.get(claim.getPersonId());
            ClaimStatus atEnd = asOfEnd.get(claim.getId());
            if (person == null || (atEnd != ClaimStatus.OPEN && atEnd != ClaimStatus.PENDING)
                    || !earlier.test(claim.getDueBy()) || person.isHeld(claim, today)
                    || (sheet != null && claim.isDeferredOn(today))) {
                continue;
            }
            BigDecimal figure = due(sheet, sheetRates, person.gradeOn(claim.getDate()), claim,
                    rounding(sheet, claim, sheetClaims));
            if (figure != null) {
                carried.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        carried.replaceAll((id, c) -> c.setScale(2));
        return carried;
    }

    /** A claim's due as the screen shows it now (within the caller's transaction); null: n/a. */
    @Transactional
    public BigDecimal claimDue(String sheetId, Claim claim) {
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        Person person = people.findById(claim.getPersonId()).orElse(null);
        if (person == null) {
            return null;
        }
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        return due(sheet, rates.ratesFor(sheetId), person.gradeOn(claim.getDate()), claim,
                rounding(sheet, claim, sheetClaims));
    }

    /** Records one SNAPSHOT line per person, in list order, with their due-total as the snapshot
     *  holds it (taken before a change of the sheet's today). While the sheet's score log is on,
     *  one SCORE line per person, in list order, with their score as the snapshot holds it, comes
     *  first. */
    @Transactional
    public void recordSnapshot(String sheetId, String user, Snapshot before) {
        Optional<Sheet> sheet = sheets.findById(sheetId);
        if (sheet.map(Sheet::isScoreLog).orElse(false)) {
            for (Figures f : before.people().values()) {
                audit.recordChange("SCORE sheet=" + sheetId + " by=" + user + " name=" + f.name()
                        + " score=" + f.score().toPlainString());
            }
        }
        // The day being left, kept on each person with their due-total as a snapshot line.
        LocalDate dayLeft = sheet.map(Sheet::getToday).orElse(null);
        for (Map.Entry<Long, Figures> e : before.people().entrySet()) {
            people.findById(e.getKey()).ifPresent(p -> p.addSnapshot(dayLeft, e.getValue().dueTotal()));
        }
        people.flush();
        for (Figures f : before.people().values()) {
            audit.recordChange("SNAPSHOT sheet=" + sheetId + " by=" + user + " name=" + f.name()
                    + " due-total=" + show(f.dueTotal()));
        }
    }

    /** Records, after the change's own audit lines, how the change moved the sheet's figures. */
    @Transactional
    public void recordMoves(String sheetId, String user, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        List<String> lines = new ArrayList<>();
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before.people().get(e.getKey());
            if (was != null && same(was.claimed(), now.claimed()) && same(was.dueTotal(), now.dueTotal())
                    && same(was.overdueTotal(), now.overdueTotal())) {
                continue;
            }
            lines.add("ROLLUP sheet=" + sheetId + " by=" + user + " person=" + now.name()
                    + " claimed=" + show(now.claimed()) + " due-total=" + show(now.dueTotal())
                    + " overdue-total=" + show(now.overdueTotal()));
        }
        if (!same(before.claimedTotal(), after.claimedTotal()) || !same(before.dueTotal(), after.dueTotal())
                || !same(before.overdueTotal(), after.overdueTotal())) {
            lines.add("TOTALS sheet=" + sheetId + " by=" + user + " claimed-total=" + show(after.claimedTotal())
                    + " due-total=" + show(after.dueTotal()) + " overdue-total=" + show(after.overdueTotal()));
        }
        // An ALERT, in list order, for each person whose due-total crossed above the alert threshold.
        BigDecimal threshold = sheets.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
        if (threshold != null) {
            for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
                Figures now = e.getValue();
                Figures was = before.people().get(e.getKey());
                boolean wasAbove = was != null && was.dueTotal() != null && was.dueTotal().compareTo(threshold) > 0;
                if (!wasAbove && now.dueTotal() != null && now.dueTotal().compareTo(threshold) > 0) {
                    lines.add("ALERT sheet=" + sheetId + " by=" + user + " name=" + now.name()
                            + " due-total=" + show(now.dueTotal()));
                }
            }
        }
        lines.forEach(audit::recordChange);
    }

    /** Records the sheet's figures as they stand now, whether or not they moved: one ROLLUP line per
     *  person (in list order), then the TOTALS line (a sheet that was just made, such as a clone). */
    @Transactional
    public void recordAll(String sheetId, String user) {
        Snapshot now = snapshot(sheetId);
        List<String> lines = new ArrayList<>();
        for (Figures f : now.people().values()) {
            lines.add("ROLLUP sheet=" + sheetId + " by=" + user + " person=" + f.name()
                    + " claimed=" + show(f.claimed()) + " due-total=" + show(f.dueTotal())
                    + " overdue-total=" + show(f.overdueTotal()));
        }
        lines.add("TOTALS sheet=" + sheetId + " by=" + user + " claimed-total=" + show(now.claimedTotal())
                + " due-total=" + show(now.dueTotal()) + " overdue-total=" + show(now.overdueTotal()));
        lines.forEach(audit::recordChange);
    }

    /** A claim's due as the screen shows it: frozen when settled, else the greater of the floor in force on
     *  its date and its figure plus, on an OPEN claim, the late charge the sheet's today puts on top of it
     *  A claim bound by a statement: the due it was bound to, late charge included. A correction: its figure alone. */
    private static BigDecimal due(Sheet sheet, List<Rate> sheetRates, String grade, Claim claim,
            RoundingMode rounding) {
        BigDecimal figure = figure(sheetRates, grade, claim, rounding);
        // A settled claim's due is frozen; a bound claim's due is the one its statement bound.
        if (sheet == null || claim.getSettledDue() != null || claim.isStated()) {
            return figure;
        }
        return sheet.liveDue(figure, claim.getDate(), sheet.lateFrom(grade, claim.getDate(), claim.getDueBy()),
                claim.bearsLateCharge() && !claim.isDeferredOn(sheet.getToday()), claim.isCorrection(), rounding);
    }

    /** How the claim's live figures round on the sheet (see {@link Sheet#roundingFor}). */
    private static RoundingMode rounding(Sheet sheet, Claim claim, List<Claim> sheetClaims) {
        return sheet == null ? RoundingMode.HALF_EVEN : sheet.roundingFor(Claim.roundingDate(claim, sheetClaims));
    }

    /** A claim's figure: fixed when settled, bound when stated, else live at the rate in force on its
     *  date for the person's grade in
     *  force on its date (null: n/a). */
    private static BigDecimal figure(List<Rate> sheetRates, String grade, Claim claim,
            RoundingMode rounding) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isStated()) {
            return claim.getStatedDue();
        }
        BigDecimal pct = rateOn(sheetRates, grade, claim.getDate(), claim.getAddedSeq());
        return pct == null ? null
                : Sheet.rateFigure(claim.getAmount(), pct, rounding);
    }

    /** The grade's rate in force on the date: the latest from-date on or before it, unless its to-date is
     *  before the date; with none on the sheet itself, the one in force at the nearest level up the
     *  sheet chain (see {@link Rate#getLevel}) that has one (none: null). */
    public static BigDecimal rateOn(List<Rate> sheetRates, String grade, LocalDate date) {
        return rateOn(sheetRates, grade, date, null);
    }

    /** As {@link #rateOn(List, String, LocalDate)}, for a claim added with {@code addedSeq} (null: the
     *  rate in force regardless of it): each rate counts at its newest version that applies to the
     *  claim (see {@link Rate#versionFor}), and not at all when none does. */
    public static BigDecimal rateOn(List<Rate> sheetRates, String grade, LocalDate date, Long addedSeq) {
        int levels = sheetRates.stream().mapToInt(Rate::getLevel).max().orElse(0);
        for (int level = 0; level <= levels; level++) {
            BigDecimal pct = rateOnLevel(sheetRates, level, grade, date, addedSeq);
            if (pct != null) {
                return pct;
            }
        }
        return null;
    }

    private static BigDecimal rateOnLevel(List<Rate> sheetRates, int level, String grade, LocalDate date,
            Long addedSeq) {
        Rate best = null;
        for (Rate stored : sheetRates) {
            Rate r = stored.versionFor(addedSeq);
            if (r == null || stored.getLevel() != level || !r.getGrade().equals(grade)
                    || (r.getFromDate() != null && r.getFromDate().isAfter(date))) {
                continue;
            }
            if (best == null || (best.getFromDate() != null ? r.getFromDate() != null && r.getFromDate().isAfter(best.getFromDate())
                    : r.getFromDate() != null)) {
                best = r;
            }
        }
        return best == null || best.endedBefore(date) ? null : best.getPct();
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String show(BigDecimal value) {
        return value == null ? "n/a" : value.setScale(2).toPlainString();
    }
}
