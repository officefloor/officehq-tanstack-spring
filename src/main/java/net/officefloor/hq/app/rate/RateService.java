package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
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

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;

    public RateService(RateRepository rates, SheetService sheets, Audit audit) {
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's rates, by grade. */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return rates.findBySheetIdOrderByGradeAsc(sheet);
    }

    /** The rate of each grade that has one. */
    @Transactional(readOnly = true)
    public Map<Grade, BigDecimal> byGrade(String sheet) {
        Map<Grade, BigDecimal> out = new EnumMap<>(Grade.class);
        for (Rate r : list(sheet)) {
            out.put(r.getGrade(), r.getPct());
        }
        return out;
    }

    /** Sets (or replaces) the grade's rate. */
    @Transactional
    public Rate set(String sheet, String user, Grade grade, BigDecimal pct) {
        sheets.today(sheet);
        Rate rate = rates.findBySheetIdAndGrade(sheet, grade).orElse(null);
        if (rate == null) {
            rate = rates.saveAndFlush(new Rate(sheet, grade, pct));
        } else {
            rate.setPct(pct);
            rates.flush();
        }
        audit.recordOnCommit("RATE_SET sheet=" + sheet + " by=" + user.strip() + " grade=" + grade
                + " rate=" + rate.getPct().toPlainString());
        return rate;
    }
}
