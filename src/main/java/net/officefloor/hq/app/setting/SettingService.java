package net.officefloor.hq.app.setting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's settings (the ones carrying a figure dated: each value in force from its from-date,
 * see {@link Sheet#record}): its clerk limit (none: no limit) and its floor (a claim's live due
 * is at least it) and its terms (a claim's due-by, fixed when it is created, is its date plus that
 * many days; a grade's own terms, when set, take their place for its people) and its late
 * percent (an overdue claim's due gains it, of its figure, per full 30 days overdue) and its
 * policy date (none: its today; a claim dated before it rounds half up, on or after it half to even)
 * and its cap (none: no cap; a person's due-total is at most it less their cut total, not below 0.00) and its proof threshold (none: no
 * threshold; a claim whose due is above the one in force on its date needs a proof to be settled)
 * and its note threshold (none: no threshold; a claim whose due is above the one in force on its date
 * cannot be opened with an empty note) and its rounding mode (none: the policy date decides; half-up
 * or half-even: a claim with it in force on its date rounds its live figures that way).
 * It also keeps the permission matrix (not dated): for each of open, settle, void, reassign, close
 * reopen and today, the roles that may take it (none: the standing rule, see {@link Sheet#STANDING_PERMISSIONS}).
 */
@Service
public class SettingService {

    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final net.officefloor.hq.app.sheet.SheetRepository sheetRepository;

    public SettingService(SheetService sheets, Audit audit, RollupService rollup,
                          net.officefloor.hq.app.sheet.SheetRepository sheetRepository) {
        this.sheetRepository = sheetRepository;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public Sheet get(String sheetId) {
        return sheets.get(sheetId);
    }

    /**
     * Saves the settings named in the change; a setting not named is left as it is. Each saved
     * setting is recorded, then the figures the change moved.
     */
    /**
     * Saves the settings named in the change; a setting not named is left as it is. A dated setting
     * (the floor, late percent, terms, a grade's terms, the clerk limit, the cap) is recorded from its
     * from-date (none given: the sheet's today), keeping the values recorded from other dates; one
     * already recorded from that date is replaced. Each saved setting is recorded (with from=<date>
     * at its end when one was given), then the figures the change moved.
     */
    @Transactional
    public Sheet save(String sheetId, String user, SettingsChange change) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Sheet sheet = sheets.get(sheetId);
        String prefix = "SETTING_CHANGED sheet=" + sheetId + " by=" + user.strip();
        if (change.parent()) {
            requireParentAllowed(sheetId, change.parentValue());
        }
        if (change.clerkLimit()) {
            dated(sheet, prefix, Sheet.CLERK_LIMIT, money(change.clerkLimitValue()), change);
        }
        change.gradeClerkLimit().forEach((grade, value) ->
                dated(sheet, prefix, Sheet.gradeClerkLimitKey(grade), money(value), change));
        if (change.floor()) {
            dated(sheet, prefix, Sheet.FLOOR, money(change.floorValue()), change);
        }
        if (change.terms()) {
            dated(sheet, prefix, Sheet.TERMS, String.valueOf(change.termsValue()), change);
        }
        change.gradeTerms().forEach((grade, days) ->
                dated(sheet, prefix, Sheet.gradeTermsKey(grade), days == null ? null : String.valueOf(days), change));
        if (change.latePct()) {
            dated(sheet, prefix, Sheet.LATE_PCT, money(change.latePctValue()), change);
        }
        if (change.policyDate()) {
            sheet.setPolicyDate(change.policyDateValue());
            audit.recordOnCommit(prefix + " key=policy-date value="
                    + (change.policyDateValue() == null ? "" : change.policyDateValue()));
        }
        if (change.periodNumberingFrom()) {
            sheet.setPeriodNumberingFrom(change.periodNumberingFromValue());
            audit.recordOnCommit(prefix + " key=period-numbering-from value="
                    + (change.periodNumberingFromValue() == null ? "" : change.periodNumberingFromValue()));
        }
        if (change.cap()) {
            dated(sheet, prefix, Sheet.CAP, money(change.capValue()), change);
        }
        if (change.proofThreshold()) {
            dated(sheet, prefix, Sheet.PROOF_THRESHOLD, money(change.proofThresholdValue()), change);
        }
        if (change.rounding()) {
            dated(sheet, prefix, Sheet.ROUNDING, change.roundingValue(), change);
        }
        if (change.noteThreshold()) {
            dated(sheet, prefix, Sheet.NOTE_THRESHOLD, money(change.noteThresholdValue()), change);
        }
        if (change.reviewThreshold()) {
            dated(sheet, prefix, Sheet.REVIEW_THRESHOLD, money(change.reviewThresholdValue()), change);
        }
        change.gradeProofThreshold().forEach((grade, value) ->
                dated(sheet, prefix, Sheet.gradeProofThresholdKey(grade), money(value), change));
        change.permissions().forEach((action, roles) -> {
            sheet.setPermission(action, roles);
            audit.recordOnCommit(prefix + " key=perm-" + action + " value=" + (roles == null ? "" : roles));
        });
        if (change.graceDays()) {
            sheet.setGraceDays(change.graceDaysValue());
            audit.recordOnCommit(prefix + " key=grace-days value="
                    + (change.graceDaysValue() == null ? "" : change.graceDaysValue()));
        }
        if (change.escalateAfter()) {
            sheet.setEscalateAfter(change.escalateAfterValue());
            audit.recordOnCommit(prefix + " key=escalate-after value="
                    + (change.escalateAfterValue() == null ? "" : change.escalateAfterValue()));
        }
        if (change.maxOpen()) {
            sheet.setMaxOpen(change.maxOpenValue());
            audit.recordOnCommit(prefix + " key=max-open value="
                    + (change.maxOpenValue() == null ? "" : change.maxOpenValue()));
        }
        if (change.scoreMid()) {
            sheet.setScoreMid(change.scoreMidValue());
            audit.recordOnCommit(prefix + " key=score-mid value="
                    + (change.scoreMidValue() == null ? "" : change.scoreMidValue()));
        }
        if (change.scoreHigh()) {
            sheet.setScoreHigh(change.scoreHighValue());
            audit.recordOnCommit(prefix + " key=score-high value="
                    + (change.scoreHighValue() == null ? "" : change.scoreHighValue()));
        }
        if (change.scoreLog()) {
            sheet.setScoreLog(change.scoreLogValue());
            audit.recordOnCommit(prefix + " key=score-log value=" + (change.scoreLogValue() ? "on" : ""));
        }
        if (change.reviewSla()) {
            sheet.setReviewSla(change.reviewSlaValue());
            audit.recordOnCommit(prefix + " key=review-sla value="
                    + (change.reviewSlaValue() == null ? "" : change.reviewSlaValue()));
        }
        if (change.pendingSla()) {
            sheet.setPendingSla(change.pendingSlaValue());
            audit.recordOnCommit(prefix + " key=pending-sla value="
                    + (change.pendingSlaValue() == null ? "" : change.pendingSlaValue()));
        }
        if (change.proofKinds()) {
            sheet.setProofKinds(change.proofKindsValue());
            audit.recordOnCommit(prefix + " key=proof-kinds value="
                    + (change.proofKindsValue() == null ? "" : change.proofKindsValue()));
        }
        if (change.defaultGrade() && change.defaultGradeValue() != null && !sheet.hasGrade(change.defaultGradeValue())) {
            throw new net.officefloor.hq.app.grade.UnknownGradeException("No grade " + change.defaultGradeValue());
        }
        if (change.defaultGrade()) {
            sheet.setDefaultGrade(change.defaultGradeValue());
            audit.recordOnCommit(prefix + " key=default-grade value="
                    + (change.defaultGradeValue() == null ? "" : change.defaultGradeValue()));
        }
        if (change.entryDate()) {
            sheet.setEntryDate(change.entryDateValue());
            audit.recordOnCommit(prefix + " key=entry-date value="
                    + (change.entryDateValue() == null ? "" : change.entryDateValue()));
        }
        if (change.pot()) {
            String pot = money(change.potValue());
            sheet.setPot(pot == null ? null : new BigDecimal(pot));
            audit.recordOnCommit(prefix + " key=pot value=" + (pot == null ? "" : pot));
        }
        if (change.alertThreshold()) {
            String threshold = money(change.alertThresholdValue());
            sheet.setAlertThreshold(threshold == null ? null : new BigDecimal(threshold));
            audit.recordOnCommit(prefix + " key=alert-threshold value=" + (threshold == null ? "" : threshold));
        }
        if (change.parent()) {
            sheet.setParentId(change.parentValue());
            audit.recordOnCommit(prefix + " key=parent value=" + (change.parentValue() == null ? "" : change.parentValue()));
        }
        if (change.fiscalStartMonth()) {
            int month = change.fiscalStartMonthValue() == null ? 1 : change.fiscalStartMonthValue();
            sheet.setFiscalStartMonth(month);
            audit.recordOnCommit(prefix + " key=fiscal-start-month value=" + month);
        }
        change.gradeGrace().forEach((grade, days) ->
                dated(sheet, prefix, Sheet.gradeGraceKey(grade), days == null ? null : String.valueOf(days), change));
        rollup.recordChanges(sheetId, user, before);
        return sheet;
    }

    /** Records a dated setting's value from its from-date (none given: the sheet's today), and audits it. */
    private void dated(Sheet sheet, String prefix, String key, String value, SettingsChange change) {
        LocalDate given = change.from().get(key);
        LocalDate from = given != null ? given : sheet.getToday();
        sheet.record(key, from, value);
        sheet.notePolicyChange(key, from, value);
        audit.recordOnCommit(prefix + " key=" + key + " value=" + (value == null ? "" : value)
                + (given != null ? " from=" + given : ""));
    }

    /**
     * Refuses (400) a parent that is the sheet itself, a sheet never loaded, or a sheet that has
     * this sheet as an ancestor (its parent, its parent's parent, ...). None (null) is always allowed.
     */
    private void requireParentAllowed(String sheetId, String parentId) {
        if (parentId == null) return;
        if (parentId.equals(sheetId)) throw new BadParentException("A sheet cannot be its own parent");
        if (sheetRepository.findById(parentId).isEmpty()) {
            throw new BadParentException("No sheet " + parentId + " has been loaded");
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String at = parentId;
        while (at != null && seen.add(at)) {
            if (at.equals(sheetId)) {
                throw new BadParentException("Sheet " + parentId + " has this sheet as an ancestor");
            }
            at = sheetRepository.findById(at).map(Sheet::getParentId).orElse(null);
        }
    }

    /** A parent refused: the sheet itself, an unknown sheet, or one descended from this sheet (400). */
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
    public static class BadParentException extends RuntimeException {
        BadParentException(String message) {
            super(message);
        }
    }

    /** An amount as recorded: two decimals; none stays none. */
    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    /**
     * Which settings to save, and their values (a clerk limit of null: no limit; a floor is never
     * null), and the from-date given for each dated key saved (absent: the sheet's today), and the
     * permission entries saved, by action (null: blank, the standing rule), in the matrix's order.
     */
    public record SettingsChange(boolean clerkLimit, BigDecimal clerkLimitValue, boolean floor, BigDecimal floorValue,
                                 boolean terms, Integer termsValue, boolean latePct, BigDecimal latePctValue,
                                 boolean policyDate, LocalDate policyDateValue,
                                 boolean periodNumberingFrom, LocalDate periodNumberingFromValue,
                                 Map<String, Integer> gradeTerms,
                                 boolean cap, BigDecimal capValue,
                                 boolean proofThreshold, BigDecimal proofThresholdValue,
                                 boolean noteThreshold, BigDecimal noteThresholdValue,
                                 Map<String, LocalDate> from,
                                 Map<String, String> permissions,
                                 boolean graceDays, Integer graceDaysValue,
                                 boolean entryDate, LocalDate entryDateValue,
                                 Map<String, Integer> gradeGrace,
                                 Map<String, BigDecimal> gradeProofThreshold,
                                 boolean pot, BigDecimal potValue,
                                 boolean parent, String parentValue,
                                 boolean fiscalStartMonth, Integer fiscalStartMonthValue,
                                 boolean alertThreshold, BigDecimal alertThresholdValue,
                                 boolean rounding, String roundingValue,
                                 boolean reviewThreshold, BigDecimal reviewThresholdValue,
                                 boolean escalateAfter, Integer escalateAfterValue,
                                 boolean reviewSla, Integer reviewSlaValue,
                                 boolean proofKinds, String proofKindsValue,
                                 boolean defaultGrade, String defaultGradeValue,
                                 Map<String, BigDecimal> gradeClerkLimit,
                                 boolean scoreMid, Integer scoreMidValue,
                                 boolean scoreHigh, Integer scoreHighValue,
                                 boolean scoreLog, boolean scoreLogValue,
                                 boolean maxOpen, Integer maxOpenValue,
                                 boolean pendingSla, Integer pendingSlaValue) {}
}
