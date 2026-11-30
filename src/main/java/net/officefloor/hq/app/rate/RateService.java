package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup) {
        this.rates = rates;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's rates, by grade, then from-date (the one from the beginning of time first). */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return rates.findBySheetIdOrderByGradeAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade)
                        .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    /** Set the grade's rate from a date (null: from the beginning of time), replacing any rate the
     *  grade had with that same from-date. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, BigDecimal pct) {
        sheets.today(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        Rate rate = rates.findExact(sheetId, grade, from).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, pct);
        } else {
            rate.setPct(pct);
        }
        rate = rates.saveAndFlush(rate);
        List<String> fields = new ArrayList<>(List.of("grade=" + grade, "rate=" + pct.toPlainString()));
        if (from != null) {
            fields.add("from=" + from);
        }
        audit.change("RATE_SET", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return rate;
    }
}
