package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Keeps the sheet's rates for each grade: lists them and sets one. Setting a rate for a grade and
 * from-date (or no from-date) that already has one keeps the value it replaces as an older version
 * ({@link RateVersion}) and makes the new percent and to-date the newest version, the one in force.
 * A to-date before the from-date is refused.
 * <p>
 * A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
 * claims added after it was saved; the claims already on the sheet keep the rates that applied to
 * them. The rates as listed (and the rate in force) do not regard this.
 */
@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RateVersionRepository versions;
    private final RoleService roles;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup,
                       RateVersionRepository versions, RoleService roles) {
        this.roles = roles;
        this.rates = rates;
        this.versions = versions;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.get(sheetId);
        return rates.listBySheet(sheetId);
    }

    /** The rates of the sheet, then of each of its parents up the line (see {@link RateRepository#lineage}). */
    @Transactional(readOnly = true)
    public List<List<Rate>> listWithAncestors(String sheetId) {
        sheets.get(sheetId);
        return rates.lineage(sheetId).stream().map(rates::listBySheet).toList();
    }

    /** The rate's older versions, newest first. */
    @Transactional(readOnly = true)
    public List<RateVersion> olderVersions(Rate rate) {
        return rates.olderVersions(rate.getId());
    }

    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        sheets.get(sheetId);
        if (from != null && to != null && to.isBefore(from)) {
            throw new InvalidDatesException();
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = pct.setScale(2, RoundingMode.UNNECESSARY);
        // Forward-only: a from-date on or after the sheet's today applies only to claims added from now on.
        LocalDate today = sheets.today(sheetId);
        Long forwardAfter = from != null && today != null && !from.isBefore(today) ? rates.nextClaimSeq() : null;
        Rate rate = (from == null
                        ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                        : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from))
                .map(r -> {
                    versions.save(new RateVersion(r));
                    r.newVersion(scaled, to, forwardAfter);
                    return r;
                })
                .orElseGet(() -> new Rate(sheetId, grade, from, to, scaled, forwardAfter));
        rate = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user.strip()
                + " grade=" + grade + " rate=" + rate.getPct().toPlainString()
                + (from != null ? " from=" + from : "")
                + (to != null ? " to=" + to : ""));
        rollup.recordChanges(sheetId, user, before);
        return rate;
    }

    /**
     * A steward withdraws the newest version of the grade's rate for the from-date (null: the one
     * with none): the version before it, when there is one, is in force again; with none, the rate
     * is gone. Refused (403) to anyone but a steward, (404) when there is no such rate.
     */
    @Transactional
    public void withdraw(String sheetId, String user, String grade, LocalDate from) {
        sheets.get(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String name = user.strip();
        if (roles.roleOf(sheetId, name) != Role.STEWARD) {
            throw new PermissionDeniedException(name + " is not a steward: only a steward may withdraw a rate");
        }
        Rate rate = (from == null
                        ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                        : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from))
                .orElseThrow(NoSuchRateException::new);
        List<RateVersion> older = rates.olderVersions(rate.getId());
        if (older.isEmpty()) {
            rates.delete(rate);
        } else {
            RateVersion previous = older.get(0);
            rate.restore(previous);
            versions.delete(previous);
            rates.save(rate);
        }
        rates.flush();
        audit.recordOnCommit("RATE_WITHDRAWN sheet=" + sheetId + " by=" + name
                + " grade=" + grade + (from != null ? " from=" + from : ""));
        rollup.recordChanges(sheetId, user, before);
    }

    /** No rate for the grade and from-date to withdraw (404). */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NoSuchRateException extends RuntimeException {
        NoSuchRateException() {
            super("No such rate");
        }
    }

    /** A to-date before the from-date: refused (400), nothing written. */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public static class InvalidDatesException extends RuntimeException {
        InvalidDatesException() {
            super("A rate's to-date may not be before its from-date");
        }
    }
}
