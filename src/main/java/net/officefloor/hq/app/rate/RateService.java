package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's rates for each grade, each in force from its from-date. */
@Service
public class RateService {

    /** Orders rates by from-date, a rate with none (from the start) first. */
    private static final Comparator<Rate> BY_FROM = Comparator.comparing(Rate::getFromDate,
            Comparator.nullsFirst(Comparator.naturalOrder()));

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade).thenComparing(BY_FROM))
                .toList();
    }

    /** The grade's rate in force on a day: the one with the latest from-date on or before it. */
    @Transactional(readOnly = true)
    public Optional<Rate> inForce(String sheetId, String grade, LocalDate day) {
        return rates.findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> r.appliesOn(day))
                .max(BY_FROM);
    }

    /** Set the grade's rate from a from-date (null: from the start), replacing one already there. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, BigDecimal pct) {
        sheets.load(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = pct.setScale(2, RoundingMode.UNNECESSARY);
        Optional<Rate> existing = from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from);
        Rate rate = existing
                .map(r -> {
                    r.setRate(value);
                    return r;
                })
                .orElseGet(() -> new Rate(sheetId, grade, from, value));
        Rate saved = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + grade + " rate=" + value.toPlainString()
                + (from != null ? " from=" + from : ""));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }
}
