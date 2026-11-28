package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.people.Grade;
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

    /** The sheet's rates, by grade; a grade without one has no rate. */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAsc(sheetId);
    }

    /** Set (or replace) the rate for a grade on the sheet. */
    @Transactional
    public Rate set(String sheetId, String user, Grade grade, BigDecimal rate) {
        sheets.load(sheetId, user);
        Rate r = rates.findBySheetIdAndGrade(sheetId, grade).orElseGet(() -> new Rate(sheetId, grade, rate));
        r.setRate(rate);
        Rate saved = rates.saveAndFlush(r);
        events.publishEvent(RateChanged.set(user, saved));
        return saved;
    }
}
