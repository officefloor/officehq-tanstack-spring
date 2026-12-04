package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.grades.GradeService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's rates for each grade, each from a from-date (or from the beginning of time). Setting
 * a grade's rate for a from-date it already has keeps the value it replaces as an older version and
 * adds a new one; the newest version is the one in force.
 */
@Service
public class RateService {

    private final RateRepository rates;
    private final RateChangeRepository changes;
    private final RateVersionRepository versions;
    private final SheetService sheets;
    private final Audit audit;
    private final Rollup rollup;
    private final ClaimRepository claims;
    private final GradeService grades;
    private final AccessService access;

    public RateService(RateRepository rates, RateChangeRepository changes,
            RateVersionRepository versions, SheetService sheets, Audit audit, Rollup rollup, ClaimRepository claims,
            GradeService grades, AccessService access) {
        this.access = access;
        this.grades = grades;
        this.claims = claims;
        this.rates = rates;
        this.changes = changes;
        this.versions = versions;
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
        // only one of the sheet's grades has a rate
        grades.requireGrade(sheetId, grade);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        LocalDate today = sheets.today(sheetId);
        // a from-date on or after the sheet's today: forward-only, for claims added from now on
        boolean forward = from != null && today != null && !from.isBefore(today);
        Rate saved = rates.findExact(sheetId, grade, from)
                .map(existing -> {
                    // the value it replaces stays kept as an older version
                    existing.newVersion(value, to);
                    // still forward-only: the claims it already applied to keep it
                    existing.setForwardAfter(!forward ? null
                            : existing.getForwardAfter() != null ? existing.getForwardAfter() : claims.lastId());
                    return rates.saveAndFlush(existing);
                })
                .orElseGet(() -> {
                    Rate fresh = new Rate(sheetId, grade, from, value);
                    fresh.setTo(to);
                    fresh.setForwardAfter(forward ? claims.lastId() : null);
                    return rates.saveAndFlush(fresh);
                });
        versions.saveAndFlush(new RateVersion(saved));
        // kept with the sheet's today, so the rates as they stood on an earlier date can be worked out
        changes.saveAndFlush(new RateChange(saved, today));
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + saved.getGrade() + " rate=" + saved.getRate().toPlainString()
                + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward withdraws a rate (a grade and from-date, blank: the one with none): its newest
     * version is removed and the version before it, when there is one, applies again; with none
     * before it the rate is gone. Not a steward: 403; no such rate: 404; a bad date: 400.
     */
    @Transactional
    public void withdraw(String sheetId, String user, String grade, String fromDate) {
        LocalDate from = fromOf(fromDate);
        sheets.load(sheetId);
        access.refuseUnlessSteward(sheetId, user, "withdraw a rate");
        Rate rate = rates.findExact(sheetId, grade, from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such rate"));
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        LocalDate today = sheets.today(sheetId);
        List<RateVersion> kept = versions.findByRateIdOrderByVersionAsc(rate.getId());
        RateVersion newest = kept.isEmpty() ? null : kept.get(kept.size() - 1);
        RateVersion previous = kept.size() < 2 ? null : kept.get(kept.size() - 2);
        if (previous == null) {
            versions.deleteAll(kept);
            versions.flush();
            changes.saveAndFlush(RateChange.withdrawal(rate, today));
            rates.delete(rate);
            rates.flush();
        } else {
            versions.delete(newest);
            versions.flush();
            rate.backTo(previous);
            Rate saved = rates.saveAndFlush(rate);
            // the version that applies again, kept as set now
            changes.saveAndFlush(new RateChange(saved, today));
        }
        audit.recordOnCommit("RATE_WITHDRAWN sheet=" + sheetId + " by=" + user + " grade=" + grade
                + (from == null ? "" : " from=" + from));
        rollup.recordChanges(sheetId, user, before);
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
