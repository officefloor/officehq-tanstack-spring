package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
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
    private final RateLogRepository log;
    private final RateChain chain;
    private final RateVersionRepository versions;
    private final ClaimRepository claims;
    private final net.officefloor.hq.app.grade.GradeService grades;
    private final net.officefloor.hq.app.role.RoleService roles;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup,
            RateLogRepository log, RateChain chain, RateVersionRepository versions, ClaimRepository claims,
            net.officefloor.hq.app.grade.GradeService grades, net.officefloor.hq.app.role.RoleService roles) {
        this.roles = roles;
        this.grades = grades;
        this.claims = claims;
        this.versions = versions;
        this.chain = chain;
        this.log = log;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /** The sheet's own rates, then those it takes from its parents (see {@link RateChain}). */
    @Transactional
    public List<Rate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return chain.ratesFor(sheetId);
    }

    /** Sets the grade's rate from the from-date (null: from the beginning of time) on the sheet,
     *  through the to-date (null: no end), replacing the rate the grade had for that same from-date.
     *  With a from-date on or after the sheet's today it is forward-only: it applies only to claims
     *  added after it is saved, the claims already there keeping the rates that applied to them. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        grades.requireGrade(sheetId, grade);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = pct.setScale(2, RoundingMode.UNNECESSARY);
        Rate rate = rates.findExact(sheetId, grade, from).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, scaled);
        } else {
            // The value replaced is kept as an older version; the new one is the newest.
            versions.save(new RateVersion(rate));
            rate.nextVersion();
        }
        rate.setPct(scaled);
        rate.setToDate(to);
        boolean forward = from != null && !from.isBefore(today);
        rate.setForwardAfter(forward ? claims.maxId() : null);
        Rate saved;
        try {
            saved = rates.saveAndFlush(rate);
        } catch (DataIntegrityViolationException e) {
            // Another user set this grade's rate for this from-date at the same moment.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "rate set meanwhile; try again");
        }
        log.saveAndFlush(new RateLog(saved, today));
        audit.recordChange("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + saved.getGrade() + " rate=" + saved.getPct().setScale(2).toPlainString()
                + (saved.getFromDate() != null ? " from=" + saved.getFromDate() : "")
                + (saved.getToDate() != null ? " to=" + saved.getToDate() : ""));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward withdraws the grade's newest rate version for the from-date (null: the one with none):
     *  the version before it, when there is one, applies again; with none the rate is gone. Refused
     *  (409) for anyone but a steward, and (404) when the sheet has no such rate of its own. */
    @Transactional
    public void withdraw(String sheetId, String user, String grade, LocalDate from) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may withdraw a rate");
        }
        Rate rate = rates.findExact(sheetId, grade, from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such rate"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        List<RateVersion> older = versions.findExact(sheetId, grade, from);
        if (older.isEmpty()) {
            log.saveAndFlush(RateLog.withdrawal(rate, today, true));
            rates.delete(rate);
            rates.flush();
        } else {
            RateVersion previous = older.get(0);
            rate.restore(previous);
            versions.delete(previous);
            Rate saved = rates.saveAndFlush(rate);
            log.saveAndFlush(RateLog.withdrawal(saved, today, false));
        }
        audit.recordChange("RATE_WITHDRAWN sheet=" + sheetId + " by=" + user + " grade=" + grade
                + (from != null ? " from=" + from : ""));
        rollup.recordMoves(sheetId, user, before);
    }
}
