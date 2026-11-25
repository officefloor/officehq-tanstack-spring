package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's rates for each grade: lists them and sets one. Setting a rate for a grade and
 * from-date (or no from-date) that already has one replaces it.
 */
@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup) {
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.get(sheetId);
        return rates.listBySheet(sheetId);
    }

    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, BigDecimal pct) {
        sheets.get(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = pct.setScale(2, RoundingMode.UNNECESSARY);
        Rate rate = (from == null
                        ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                        : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from))
                .map(r -> {
                    r.setPct(scaled);
                    return r;
                })
                .orElseGet(() -> new Rate(sheetId, grade, from, scaled));
        rate = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user.strip()
                + " grade=" + grade + " rate=" + rate.getPct().toPlainString()
                + (from != null ? " from=" + from : ""));
        rollup.recordChanges(sheetId, user, before);
        return rate;
    }
}
