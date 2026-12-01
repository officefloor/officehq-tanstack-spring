package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's rate for each grade. Setting a grade's rate replaces the one it had. */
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

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAsc(sheetId);
    }

    @Transactional
    public Rate set(String sheetId, String user, String grade, String percent) {
        sheets.load(sheetId);
        BigDecimal value = new BigDecimal(percent.strip()).setScale(2, RoundingMode.UNNECESSARY);
        Rate rate = rates.findById(new Rate.Key(sheetId, grade)).orElseGet(() -> new Rate(sheetId, grade, value));
        rate.setRate(value);
        Rate saved = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + saved.getGrade() + " rate=" + saved.getRate().toPlainString());
        return saved;
    }
}
