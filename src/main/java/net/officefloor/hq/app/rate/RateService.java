package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RateService {

    /** Orders rates by from-date, a rate with none (the beginning of time) first. */
    private static final Comparator<Rate> BY_FROM = Comparator.comparing(Rate::getFromDate,
            Comparator.nullsFirst(Comparator.naturalOrder()));

    private final RateRepository rates;
    private final RateVersionRepository versions;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final ClaimRepository claims;
    private final GradeService grades;
    private final RoleService roles;

    public RateService(RateRepository rates, RateVersionRepository versions, SheetService sheets, Audit audit,
            RollupService rollup, ClaimRepository claims, GradeService grades, RoleService roles) {
        this.roles = roles;
        this.claims = claims;
        this.grades = grades;
        this.versions = versions;
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * The rates set on a sheet, by grade then from-date (none first), followed by those it inherits up
     * its parent chain (each marked with its level), level by level in the same order.
     */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        List<Rate> all = new ArrayList<>(rollup.chainRates(sheetId));
        all.sort(Comparator.comparingInt(Rate::getLevel).thenComparing(Rate::getGrade).thenComparing(BY_FROM));
        return all;
    }

    /**
     * The grade's rate in force on a date: the one whose from-date is the latest on or before it (a
     * rate with no from-date applies from the beginning of time); none when no rate applies yet, or
     * when that rate's to-date is before the date. With none on the sheet, its parent's in force then,
     * and so on up to three sheets up the chain.
     */
    @Transactional(readOnly = true)
    public Optional<Rate> inForce(String sheetId, String grade, LocalDate on) {
        return RollupService.inForce(rollup.chainRates(sheetId), grade, on);
    }

    /**
     * An amount's due for a grade on a date: the amount times the rate in force then, divided by 100
     * and rounded to two decimals the given way — the rate figure alone, unfloored; none (n/a) when no
     * rate of the grade applies then.
     */
    @Transactional(readOnly = true)
    public BigDecimal dueOn(String sheetId, String grade, BigDecimal amount, LocalDate on, RoundingMode rounding) {
        return dueOn(sheetId, grade, amount, on, null, rounding);
    }

    /**
     * As above, for a claim added at {@code addedSeq} (none: one not added yet): a forward-only rate
     * saved after it was added does not apply to it.
     */
    @Transactional(readOnly = true)
    public BigDecimal dueOn(String sheetId, String grade, BigDecimal amount, LocalDate on, Long addedSeq,
            RoundingMode rounding) {
        return RollupService.inForce(rollup.chainRates(sheetId), grade, on, addedSeq)
                .map(r -> RollupService.applyRate(amount, r.getPct(), rounding))
                .orElse(null);
    }

    /**
     * Set a grade's rate from a from-date (none: from the beginning of time). When it already has one
     * there, the value it replaces is kept as an older version and the new one, its newest version, is
     * the rate in force.
     */
    @Transactional
    public Rate set(String sheetId, String grade, BigDecimal pct, LocalDate from, LocalDate to, String by) {
        grades.requireExists(sheetId, grade);
        if (to != null && from != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to-date is before the from-date");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        LocalDate today = sheets.load(sheetId).getToday();
        // a rate from today on or later is forward-only: it applies to claims added from now on
        Long forwardSeq = from != null && today != null && !from.isBefore(today) ? claims.nextAddedSeq() : null;
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from)).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, pct, from);
            rate.setForward(forwardSeq, null);
        } else {
            versions.save(RateVersion.of(rate));
            rate.replace(pct, forwardSeq);
            rate.setVersion(rate.getVersion() + 1);
        }
        rate.setToDate(to);
        Rate saved;
        try {
            saved = rates.saveAndFlush(rate);
            versions.flush();
        } catch (DataIntegrityViolationException e) {
            // another user set this grade's rate for this from-date at the same moment
            throw new ResponseStatusException(HttpStatus.CONFLICT, "rate changed meanwhile; try again");
        }
        String shown = pct.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        List<Object> fields = new ArrayList<>(List.of("grade", grade, "rate", shown));
        if (from != null) {
            fields.addAll(List.of("from", from));
        }
        if (to != null) {
            fields.addAll(List.of("to", to));
        }
        audit.change("RATE_SET", sheetId, by, fields.toArray());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Withdraw a grade's rate from a from-date (none: from the beginning of time) — a steward only
     * (403 otherwise; 404 when the sheet has no such rate). Its newest version is removed: the version
     * before it, when there is one, applies again; with none the rate is gone.
     */
    @Transactional
    public void withdraw(String sheetId, String grade, LocalDate from, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may withdraw a rate");
        }
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such rate"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        RateVersion previous = rate.getVersion() > 1
                ? versions.findByRateIdAndVersion(rate.getId(), rate.getVersion() - 1).orElse(null)
                : null;
        if (previous == null) {
            for (RateVersion v : versions.findByRateIdOrderByVersionAsc(rate.getId())) {
                versions.delete(v);
            }
            versions.flush();
            rates.delete(rate);
            rates.flush();
        } else {
            rate.restore(previous);
            versions.delete(previous);
            versions.flush();
            rates.saveAndFlush(rate);
        }
        List<Object> fields = new ArrayList<>(List.of("grade", grade));
        if (from != null) {
            fields.addAll(List.of("from", from));
        }
        audit.change("RATE_WITHDRAWN", sheetId, by, fields.toArray());
        rollup.report(sheetId, by, before);
    }
}
