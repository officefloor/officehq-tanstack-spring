package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateService {

    /** By grade, then from-date with the undated rate (from the beginning of time) first. */
    private static final Comparator<Rate> ORDER = Comparator.comparing(Rate::getGrade)
            .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder()));

    /**
     * The rates of a sheet, able to say which rate of a grade is in force on a date: the one whose
     * from-date is the latest on or before it, an undated rate applying from the beginning of time.
     * A rate applies through its to-date: a date after the to-date of the rate that would apply has
     * no rate in force.
     *
     * <p>For a claim, a forward-only rate set (one saved with a from-date on or after the sheet's
     * today) counts only when the claim was added after it: the claim sees each rate as its last set
     * that applies to it, and a rate none of whose sets applies to it is not there for it.
     */
    public static final class Rates {

        /** One rate (a grade and from-date): its value now and the sets that made it, oldest first. */
        private record Entry(LocalDate from, BigDecimal pct, LocalDate to, List<RateChange> sets) {

            /** The entry as a claim added at {@code addedSeq} sees it (null: as it stands); null when absent. */
            Entry seenBy(Long addedSeq) {
                if (addedSeq == null || sets.isEmpty()) {
                    return this;
                }
                for (int i = sets.size() - 1; i >= 0; i--) {
                    RateChange c = sets.get(i);
                    if (c.appliesTo(addedSeq)) {
                        return new Entry(from, c.getPct(), c.getTo(), List.of());
                    }
                }
                return null;
            }
        }

        private final Map<Grade, List<Entry>> byGrade = new java.util.HashMap<>();
        private final Rates parent;
        private final Rates source;

        /** The rates, falling back on the parent's (null: none) for a grade with none in force on a date. */
        Rates(List<Rate> sorted, List<RateChange> sets, Rates parent) {
            this(sorted, sets, parent, null);
        }

        /**
         * The rates, falling back on the parent's (null: none) for a grade with none in force on a
         * date, then, with none there either, on those of the sheet it was cloned from (null: none).
         */
        Rates(List<Rate> sorted, List<RateChange> sets, Rates parent, Rates source) {
            this.parent = parent;
            this.source = source;
            Map<String, List<RateChange>> setsOf = new java.util.HashMap<>();
            for (RateChange c : sets) {
                setsOf.computeIfAbsent(c.getGrade() + "#" + c.getFrom(), k -> new ArrayList<>()).add(c);
            }
            for (Rate r : sorted) {
                byGrade.computeIfAbsent(r.getGrade(), g -> new ArrayList<>()).add(new Entry(r.getFrom(), r.getPct(),
                        r.getTo(), setsOf.getOrDefault(r.getGrade() + "#" + r.getFrom(), List.of())));
            }
        }

        /** The grade's percent in force on the date, else the parent sheet's; null when none applies. */
        public BigDecimal on(Grade grade, LocalDate date) {
            return on(grade, date, null);
        }

        /**
         * The grade's percent on the date for a claim added at {@code addedSeq} (null: every rate
         * counts), else the parent sheet's; null when none applies.
         */
        public BigDecimal on(Grade grade, LocalDate date, Long addedSeq) {
            BigDecimal own = ownOn(grade, date, addedSeq);
            if (own == null && parent != null) {
                own = parent.on(grade, date, addedSeq);
            }
            if (own == null && source != null) {
                own = source.on(grade, date, addedSeq);
            }
            return own;
        }

        private BigDecimal ownOn(Grade grade, LocalDate date, Long addedSeq) {
            Entry applies = null;
            for (Entry e : byGrade.getOrDefault(grade, List.of())) {
                if (e.from() == null || !e.from().isAfter(date)) {
                    Entry seen = e.seenBy(addedSeq);
                    if (seen != null) {
                        applies = seen;
                    }
                }
            }
            if (applies == null || (applies.to() != null && applies.to().isBefore(date))) {
                return null;
            }
            return applies.pct();
        }
    }

    private final RateRepository rates;
    private final RateChangeRepository changes;
    private final RateVersionRepository versions;
    private final SheetService sheets;
    private final Audit audit;
    private final net.officefloor.hq.app.grade.GradeCatalog grades;
    private final net.officefloor.hq.app.access.AccessService access;

    public RateService(RateRepository rates, RateChangeRepository changes,
            RateVersionRepository versions, SheetService sheets, Audit audit,
            net.officefloor.hq.app.grade.GradeCatalog grades, net.officefloor.hq.app.access.AccessService access) {
        this.access = access;
        this.grades = grades;
        this.rates = rates;
        this.changes = changes;
        this.versions = versions;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's rates, by grade and then from-date (undated first). */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return rates.findBySheetId(sheet).stream().sorted(ORDER).toList();
    }

    /** How many levels of parent sheets a rate is looked up through. */
    private static final int PARENT_LEVELS = 3;

    /**
     * The sheet's rates, to look up the one in force on a date; a grade with none in force on a date
     * uses the parent sheet's, then the parent's parent, up to three levels up.
     */
    @Transactional(readOnly = true)
    public Rates rates(String sheet) {
        return new Rates(list(sheet), changes.findBySheetIdOrderByIdAsc(sheet), parentRates(sheet, PARENT_LEVELS, null),
                sourceRates(sheet, null, new java.util.HashSet<>(List.of(sheet))));
    }

    /**
     * The rates of the sheet the sheet was cloned from, with its parents and its own source (and so
     * on); null when the sheet is not a clone. A sheet already looked through is not looked at again.
     */
    private Rates sourceRates(String sheet, LocalDate asOf, java.util.Set<String> seen) {
        String source = sheets.cloneSource(sheet);
        if (source == null || !sheets.exists(source) || !seen.add(source)) {
            return null;
        }
        List<Rate> own = asOf == null ? list(source) : ratesAsOfList(source, asOf);
        return new Rates(own, setsAsOf(source, asOf), parentRates(source, PARENT_LEVELS, asOf),
                sourceRates(source, asOf, seen));
    }

    /** The rates of the sheet's parent chain, up to the levels given; null when there is none. */
    private Rates parentRates(String sheet, int levels, LocalDate asOf) {
        String parent = levels > 0 ? sheets.parent(sheet) : null;
        if (parent == null || !sheets.exists(parent)) {
            return null;
        }
        Rates up = parentRates(parent, levels - 1, asOf);
        List<Rate> own = asOf == null ? list(parent) : ratesAsOfList(parent, asOf);
        return new Rates(own, setsAsOf(parent, asOf), up);
    }

    /**
     * The sheet's rates as they stood after every rate set while the sheet's today was on or before
     * the date: the sets replayed in order, each replacing the one with the same grade and from-date.
     */
    @Transactional(readOnly = true)
    public Rates ratesAsOf(String sheet, LocalDate asOf) {
        return new Rates(ratesAsOfList(sheet, asOf), setsAsOf(sheet, asOf), parentRates(sheet, PARENT_LEVELS, asOf),
                sourceRates(sheet, asOf, new java.util.HashSet<>(List.of(sheet))));
    }

    /** The sheet's rate sets in the order made, only those made while its today was on or before
     *  {@code asOf} (null: all of them). */
    private List<RateChange> setsAsOf(String sheet, LocalDate asOf) {
        return changes.findBySheetIdOrderByIdAsc(sheet).stream()
                .filter(c -> asOf == null || !c.getSetOn().isAfter(asOf)).toList();
    }

    private List<Rate> ratesAsOfList(String sheet, LocalDate asOf) {
        sheets.today(sheet);
        Map<String, Rate> byKey = new java.util.LinkedHashMap<>();
        for (RateChange c : changes.findBySheetIdOrderByIdAsc(sheet)) {
            if (!c.getSetOn().isAfter(asOf)) {
                byKey.put(c.getGrade() + "#" + c.getFrom(),
                        new Rate(sheet, c.getGrade(), c.getFrom(), c.getTo(), c.getPct()));
            }
        }
        return byKey.values().stream().sorted(ORDER).toList();
    }

    /** The percent of each grade in force on the sheet's today (grades with none are left out). */
    @Transactional(readOnly = true)
    public Map<Grade, BigDecimal> current(String sheet) {
        LocalDate today = sheets.today(sheet);
        Rates all = rates(sheet);
        Map<Grade, BigDecimal> out = new java.util.LinkedHashMap<>();
        for (Grade g : grades.of(sheet)) {
            BigDecimal pct = all.on(g, today);
            if (pct != null) {
                out.put(g, pct);
            }
        }
        return out;
    }

    /**
     * For each grade, the percent in force on the first day of each month of the sheet's today's
     * calendar year, by month ("YYYY-MM", January first); null for a month with none in force.
     */
    @Transactional(readOnly = true)
    public Map<Grade, Map<String, BigDecimal>> calendar(String sheet) {
        int year = sheets.today(sheet).getYear();
        Rates all = rates(sheet);
        Map<Grade, Map<String, BigDecimal>> out = new java.util.LinkedHashMap<>();
        for (Grade g : grades.of(sheet)) {
            Map<String, BigDecimal> months = new java.util.LinkedHashMap<>();
            for (int m = 1; m <= 12; m++) {
                LocalDate first = LocalDate.of(year, m, 1);
                months.put(String.format("%04d-%02d", year, m), all.on(g, first));
            }
            out.put(g, months);
        }
        return out;
    }

    /**
     * Sets the grade's rate from the date (null: from the beginning of time) through the to-date
     * (null: no end). Set with a from-date on or after the sheet's today, it is forward-only: it
     * applies only to the claims added after it, the claims already there keeping the rates that
     * applied to them. A rate with the same from-date keeps its value as an older version and takes the
     * new one as its newest version, the one in force. A to-date before the from-date is refused.
     */
    @Transactional
    public Rate set(String sheet, String user, Grade grade, LocalDate from, LocalDate to, BigDecimal pct) {
        LocalDate today = sheets.today(sheet);
        grades.require(sheet, grade);
        if (from != null && to != null && to.isBefore(from)) {
            throw new RateRefusedException(grade, from, to);
        }
        Rate rate = (from == null ? rates.findBySheetIdAndGradeAndFromIsNull(sheet, grade)
                : rates.findBySheetIdAndGradeAndFrom(sheet, grade, from)).orElse(null);
        if (rate == null) {
            rate = rates.saveAndFlush(new Rate(sheet, grade, from, to, pct));
        } else {
            rate.addVersion(pct, to);
            rates.flush();
        }
        versions.save(new RateVersion(rate.getId(), rate.getVersion(), rate.getPct(), rate.getTo()));
        // saved with a from-date on or after today: forward-only, for the claims added from now on
        Long forwardSeq = from != null && !from.isBefore(today) ? changes.nextAddedSeq() : null;
        changes.save(new RateChange(sheet, grade, from, to, rate.getPct(), today, forwardSeq));
        audit.recordOnCommit("RATE_SET sheet=" + sheet + " by=" + user.strip() + " grade=" + grade
                + " rate=" + rate.getPct().toPlainString() + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to));
        return rate;
    }

    /**
     * Withdraws the newest version of the grade's rate from the date (null: from the beginning of
     * time): the version before it, when there is one, applies again; with none the rate is gone.
     * Refused unless the user is a steward, or when there is no such rate.
     */
    @Transactional
    public Rate withdraw(String sheet, String user, Grade grade, LocalDate from) {
        sheets.today(sheet);
        if (!access.isSteward(sheet, user)) {
            throw new RateWithdrawRefusedException("Only a steward may withdraw a rate");
        }
        Rate rate = (from == null ? rates.findBySheetIdAndGradeAndFromIsNull(sheet, grade)
                : rates.findBySheetIdAndGradeAndFrom(sheet, grade, from))
                .orElseThrow(() -> new RateNotFoundException(grade, from));
        List<RateVersion> all = versions.findByRateIdOrderByVersionAsc(rate.getId());
        all.stream().filter(v -> v.getVersion() >= rate.getVersion()).forEach(versions::delete);
        // the set that made the newest version goes too, so a replay sees the version before it
        List<RateChange> sets = changes.findBySheetIdOrderByIdAsc(sheet).stream()
                .filter(c -> c.getGrade().equals(grade) && java.util.Objects.equals(c.getFrom(), from)).toList();
        if (!sets.isEmpty()) {
            changes.delete(sets.get(sets.size() - 1));
        }
        RateVersion before = all.stream().filter(v -> v.getVersion() == rate.getVersion() - 1).findFirst()
                .orElse(null);
        if (before == null) {
            rates.delete(rate);
        } else {
            rate.withdrawVersion(before.getPct(), before.getTo());
        }
        rates.flush();
        audit.recordOnCommit("RATE_WITHDRAWN sheet=" + sheet + " by=" + user.strip() + " grade=" + grade
                + (from == null ? "" : " from=" + from));
        return before == null ? null : rate;
    }
}
