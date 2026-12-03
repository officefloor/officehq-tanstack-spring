package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's rates for each grade, each from a from-date (or from the beginning of time). Setting
 * a grade's rate for a from-date it already has replaces that rate.
 */
@Service
public class RateService {

    private final RateRepository rates;
    private final RateChangeRepository changes;
    private final SheetService sheets;
    private final Audit audit;
    private final Rollup rollup;

    public RateService(RateRepository rates, RateChangeRepository changes, SheetService sheets, Audit audit,
            Rollup rollup) {
        this.rates = rates;
        this.changes = changes;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAsc(sheetId);
    }

    @Transactional
    public Rate set(String sheetId, String user, String grade, String percent, String fromDate, String toDate) {
        BigDecimal value = new BigDecimal(percent.strip()).setScale(2, RoundingMode.UNNECESSARY);
        LocalDate from = fromOf(fromDate);
        LocalDate to = fromOf(toDate);
        if (to != null && from != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to-date before from-date");
        }
        sheets.load(sheetId);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Rate rate = rates.findExact(sheetId, grade, from).orElseGet(() -> new Rate(sheetId, grade, from, value));
        rate.setRate(value);
        rate.setTo(to);
        Rate saved = rates.saveAndFlush(rate);
        // kept with the sheet's today, so the rates as they stood on an earlier date can be worked out
        changes.saveAndFlush(new RateChange(saved, sheets.today(sheetId)));
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + saved.getGrade() + " rate=" + saved.getRate().toPlainString()
                + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The date given, or null (from-date: the beginning of time; to-date: none) when blank; anything else is refused (400). */
    private static LocalDate fromOf(String fromDate) {
        String date = fromDate == null ? "" : fromDate.strip();
        if (date.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }
}
