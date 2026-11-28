package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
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

    /** The sheet's rates, by grade and then from-date (one with no from-date first); a grade without one has no rate. */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade)
                        .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    /** Set the rate for a grade from a from-date (null: from the beginning); one already set for that grade and
     *  from-date is replaced. */
    @Transactional
    public Rate set(String sheetId, String user, Grade grade, LocalDate from, BigDecimal rate) {
        sheets.load(sheetId, user);
        Rate r = (from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from))
                .orElseGet(() -> new Rate(sheetId, grade, from, rate));
        r.setRate(rate);
        Rate saved = rates.saveAndFlush(r);
        events.publishEvent(RateChanged.set(user, saved));
        return saved;
    }
}
