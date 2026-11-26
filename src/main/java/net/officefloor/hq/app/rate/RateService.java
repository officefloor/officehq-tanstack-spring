package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;

    public RateService(RateRepository rates, SheetService sheets, ApplicationEventPublisher events,
            RollupService rollup) {
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.get(sheetId);
        return rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId);
    }

    /**
     * Set the grade's rate from the from-date (null: from the beginning of time), replacing any rate
     * it had with that same from-date. Setting the same rate again is still recorded.
     */
    @Transactional
    public Rate set(String sheetId, String grade, LocalDate from, BigDecimal pct, String user) {
        return rollup.tracking(sheetId, user, () -> {
            sheets.get(sheetId);
            Rate rate = rates.findExact(sheetId, grade, from).orElseGet(() -> new Rate(sheetId, grade, from, pct));
            rate.setPct(pct);
            Rate saved = rates.save(rate);
            List<String> fields = new ArrayList<>(List.of(
                    "grade=" + saved.getGrade(), "rate=" + saved.getPct().setScale(2).toPlainString()));
            if (from != null) {
                fields.add("from=" + from);
            }
            events.publishEvent(new AuditEvent("RATE_SET", sheetId, user.strip(), fields.toArray(String[]::new)));
            return saved;
        });
    }
}
