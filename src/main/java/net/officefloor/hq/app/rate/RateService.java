package net.officefloor.hq.app.rate;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    private final ViewerGuard viewers;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, ViewerGuard viewers) {
        this.viewers = viewers;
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

    /** Set the grade's rate from a date (null: from the beginning of time) through a date (null: no
     *  end; refused when before the from-date), replacing any rate the
     *  grade had with that same from-date. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A to-date is not before the from-date");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        Rate rate = rates.findExact(sheetId, grade, from).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, to, pct);
        } else {
            rate.setPct(pct);
            rate.setTo(to);
        }
        rate = rates.saveAndFlush(rate);
        List<String> fields = new ArrayList<>(List.of("grade=" + grade, "rate=" + pct.toPlainString()));
        if (from != null) {
            fields.add("from=" + from);
        }
        if (to != null) {
            fields.add("to=" + to);
        }
        audit.change("RATE_SET", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return rate;
    }
}
