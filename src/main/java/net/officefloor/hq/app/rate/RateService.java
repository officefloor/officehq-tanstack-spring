package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public RateService(RateRepository rates, SheetService sheets, ApplicationEventPublisher events) {
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.get(sheetId);
        return rates.findBySheetIdOrderByGradeAsc(sheetId);
    }

    /** Set the grade's rate, replacing any it had. Setting the same rate again is still recorded. */
    @Transactional
    public Rate set(String sheetId, String grade, BigDecimal pct, String user) {
        sheets.get(sheetId);
        Rate rate = rates.findBySheetIdAndGrade(sheetId, grade).orElseGet(() -> new Rate(sheetId, grade, pct));
        rate.setPct(pct);
        Rate saved = rates.save(rate);
        events.publishEvent(new AuditEvent("RATE_SET", sheetId, user.strip(),
                "grade=" + saved.getGrade(), "rate=" + saved.getPct().setScale(2).toPlainString()));
        return saved;
    }
}
