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
     */
    public static final class Rates {

        private final Map<Grade, List<Rate>> byGrade = new EnumMap<>(Grade.class);
        private final Rates parent;

        Rates(List<Rate> sorted) {
            this(sorted, null);
        }

        /** The rates, falling back on the parent's (null: none) for a grade with none in force on a date. */
        Rates(List<Rate> sorted, Rates parent) {
            this.parent = parent;
            for (Rate r : sorted) {
                byGrade.computeIfAbsent(r.getGrade(), g -> new ArrayList<>()).add(r);
            }
        }

        /** The grade's percent in force on the date, else the parent sheet's; null when none applies. */
        public BigDecimal on(Grade grade, LocalDate date) {
            BigDecimal own = ownOn(grade, date);
            return own != null || parent == null ? own : parent.on(grade, date);
        }

        private BigDecimal ownOn(Grade grade, LocalDate date) {
            Rate applies = null;
            for (Rate r : byGrade.getOrDefault(grade, List.of())) {
                if (r.getFrom() == null || !r.getFrom().isAfter(date)) {
                    applies = r;
                }
            }
            if (applies == null || (applies.getTo() != null && applies.getTo().isBefore(date))) {
                return null;
            }
            return applies.getPct();
        }
    }

    private final RateRepository rates;
    private final RateChangeRepository changes;
    private final RateVersionRepository versions;
    private final SheetService sheets;
    private final Audit audit;

    public RateService(RateRepository rates, RateChangeRepository changes,
            RateVersionRepository versions, SheetService sheets, Audit audit) {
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
        return new Rates(list(sheet), parentRates(sheet, PARENT_LEVELS, null));
    }

    /** The rates of the sheet's parent chain, up to the levels given; null when there is none. */
    private Rates parentRates(String sheet, int levels, LocalDate asOf) {
        String parent = levels > 0 ? sheets.parent(sheet) : null;
        if (parent == null || !sheets.exists(parent)) {
            return null;
        }
        Rates up = parentRates(parent, levels - 1, asOf);
        List<Rate> own = asOf == null ? list(parent) : ratesAsOfList(parent, asOf);
        return new Rates(own, up);
    }

    /**
     * The sheet's rates as they stood after every rate set while the sheet's today was on or before
     * the date: the sets replayed in order, each replacing the one with the same grade and from-date.
     */
    @Transactional(readOnly = true)
    public Rates ratesAsOf(String sheet, LocalDate asOf) {
        return new Rates(ratesAsOfList(sheet, asOf), parentRates(sheet, PARENT_LEVELS, asOf));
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
        Map<Grade, BigDecimal> out = new EnumMap<>(Grade.class);
        for (Grade g : Grade.values()) {
            BigDecimal pct = all.on(g, today);
            if (pct != null) {
                out.put(g, pct);
            }
        }
        return out;
    }

    /**
     * Sets the grade's rate from the date (null: from the beginning of time) through the to-date
     * (null: no end). A rate with the same from-date keeps its value as an older version and takes the
     * new one as its newest version, the one in force. A to-date before the from-date is refused.
     */
    @Transactional
    public Rate set(String sheet, String user, Grade grade, LocalDate from, LocalDate to, BigDecimal pct) {
        LocalDate today = sheets.today(sheet);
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
        changes.save(new RateChange(sheet, grade, from, to, rate.getPct(), today));
        audit.recordOnCommit("RATE_SET sheet=" + sheet + " by=" + user.strip() + " grade=" + grade
                + " rate=" + rate.getPct().toPlainString() + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to));
        return rate;
    }
}
