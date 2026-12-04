package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The rate set for each grade on each sheet. */
@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RateChain chain;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, RateChain chain) {
        this.chain = chain;
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * The sheet's own rates, by grade then from-date, then those of its ancestors it falls back to
     * (each tagged with its level); a grade with no rate is absent.
     */
    @Transactional
    public List<Rate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return chain.of(sheetId);
    }

    /**
     * Set the rate for a grade from a date (null: from the beginning of time). A rate for the same
     * grade and from-date is replaced. It applies through its to-date when one is given; a to-date
     * before the from-date is refused.
     */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rate's to-date is on or after its from-date.");
        }
        sheets.load(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from)).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, to, pct);
        } else {
            rate.setPct(pct);
            rate.setTo(to);
        }
        Rate saved = rates.saveAndFlush(rate);
        List<String> fields = new ArrayList<>(
                List.of("grade=" + saved.getGrade(), "rate=" + saved.getPct().toPlainString()));
        if (saved.getFrom() != null) {
            fields.add("from=" + saved.getFrom());
        }
        if (saved.getTo() != null) {
            fields.add("to=" + saved.getTo());
        }
        audit.change("RATE_SET", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
        return saved;
    }
}
