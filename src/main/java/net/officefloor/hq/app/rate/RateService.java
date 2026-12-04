package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The rate set for each grade on each sheet. */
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

    /** The sheet's rates, by grade; a grade with no rate is absent. */
    @Transactional
    public List<Rate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return rates.findBySheetIdOrderByGradeAsc(sheetId);
    }

    /** Set (or replace) the rate for a grade. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, BigDecimal pct) {
        sheets.load(sheetId, user);
        Rate rate = rates.findById(new Rate.Key(sheetId, grade)).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, pct);
        } else {
            rate.setPct(pct);
        }
        Rate saved = rates.saveAndFlush(rate);
        audit.change("RATE_SET", sheetId, user, "grade=" + saved.getGrade(), "rate=" + saved.getPct().toPlainString());
        return saved;
    }
}
