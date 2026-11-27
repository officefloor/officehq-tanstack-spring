package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RateService {

    private final RateRepository rates;
    private final RateVersionRepository versions;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final SheetParentRepository parents;

    private final net.officefloor.hq.app.grade.GradeService grades;

    public RateService(RateRepository rates, RateVersionRepository versions, SheetService sheets, ApplicationEventPublisher events,
            RollupService rollup, SheetParentRepository parents, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.parents = parents;
        this.rollup = rollup;
        this.rates = rates;
        this.versions = versions;
        this.sheets = sheets;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.get(sheetId);
        return rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId);
    }

    /** A rate a sheet falls back on: level 0 is the sheet's own, 1 its parent's, and so on. */
    public record Leveled(Rate rate, int level) {
    }

    /**
     * The sheet's own rates (level 0), then those of its ancestors up to three levels up (level 1 its
     * parent's, ...), each by grade then from-date.
     */
    @Transactional(readOnly = true)
    public List<Leveled> listWithAncestors(String sheetId) {
        List<Leveled> out = new ArrayList<>();
        list(sheetId).forEach(r -> out.add(new Leveled(r, 0)));
        int level = 0;
        for (String ancestor : parents.rateSources(sheetId)) {
            level++;
            for (Rate r : rates.findBySheetIdOrderByGradeAscFromDateAsc(ancestor)) {
                out.add(new Leveled(r, level));
            }
        }
        return out;
    }

    /**
     * Set the grade's rate from the from-date (null: from the beginning of time). When the grade
     * already has a rate with that same from-date, the values it held are kept as an older version and
     * the new ones become its newest version (the one in force); through an optional to-date (a to-date before the from-date is
     * refused). Setting the same rate again is still recorded.
     */
    @Transactional
    public Rate set(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct, String user) {
        sheets.get(sheetId);
        grades.requireGrade(sheetId, grade);
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The rate ends before it starts");
        }
        return rollup.tracking(sheetId, user, () -> {
            // Forward-only: saved with a from-date on or after the sheet's today, it applies only to
            // claims added after it; the claims already on the sheet keep the rates they had.
            LocalDate today = sheets.today(sheetId);
            Long forwardAfter = from != null && today != null && !from.isBefore(today) ? rates.nextForwardAfter() : null;
            Rate saved = rates.findExact(sheetId, grade, from).map(existing -> {
                versions.save(existing.supersede(pct, to, forwardAfter));
                return rates.save(existing);
            }).orElseGet(() -> {
                Rate rate = new Rate(sheetId, grade, from, pct);
                rate.setToDate(to);
                rate.setForwardAfter(forwardAfter);
                return rates.save(rate);
            });
            List<String> fields = new ArrayList<>(List.of(
                    "grade=" + saved.getGrade(), "rate=" + saved.getPct().setScale(2).toPlainString()));
            if (from != null) {
                fields.add("from=" + from);
            }
            if (to != null) {
                fields.add("to=" + to);
            }
            events.publishEvent(new AuditEvent("RATE_SET", sheetId, user.strip(), fields.toArray(String[]::new)));
            return saved;
        });
    }

    /**
     * Withdraw the newest version of the grade's rate with this from-date (null: the one with no
     * from-date): the version before it, when there is one, applies again; with none the rate is gone.
     * Refused (404) when the sheet holds no such rate.
     */
    @Transactional
    public void withdraw(String sheetId, String grade, LocalDate from, String user) {
        sheets.get(sheetId);
        Rate rate = rates.findExact(sheetId, grade, from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such rate"));
        rollup.tracking(sheetId, user, () -> {
            List<RateVersion> older = versions.findByRateIdOrderByVersionDesc(rate.getId());
            if (older.isEmpty()) {
                rates.delete(rate);
            } else {
                RateVersion previous = older.get(0);
                rate.restore(previous);
                versions.delete(previous);
                rates.save(rate);
            }
            List<String> fields = new ArrayList<>(List.of("grade=" + grade));
            if (from != null) {
                fields.add("from=" + from);
            }
            events.publishEvent(new AuditEvent("RATE_WITHDRAWN", sheetId, user.strip(), fields.toArray(String[]::new)));
            return rate;
        });
    }
}
