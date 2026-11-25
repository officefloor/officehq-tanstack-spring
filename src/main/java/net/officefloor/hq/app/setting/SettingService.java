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
 * Keeps the sheet's settings: its clerk limit (none: no limit) and its floor (a claim's live due
 * is at least it) and its terms (a claim's due-by, fixed when it is created, is its date plus that
 * many days; a grade's own terms, when set, take their place for its people) and its late
 * percent (an overdue claim's due gains it, of its figure, per full 30 days overdue) and its
 * policy date (none: its today; a claim dated before it rounds half up, on or after it half to even)
 * and its cap (none: no cap; a person's due-total is at most it).
 */
@Service
public class SettingService {

    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public SettingService(SheetService sheets, Audit audit, RollupService rollup) {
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
    @Transactional
    public Sheet save(String sheetId, String user, SettingsChange change) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Sheet sheet = sheets.get(sheetId);
        String prefix = "SETTING_CHANGED sheet=" + sheetId + " by=" + user.strip();
        if (change.clerkLimit()) {
            BigDecimal scaled = change.clerkLimitValue() == null ? null
                    : change.clerkLimitValue().setScale(2, RoundingMode.UNNECESSARY);
            sheet.setClerkLimit(scaled);
            audit.recordOnCommit(prefix + " key=clerk-limit value=" + (scaled == null ? "" : scaled.toPlainString()));
        }
        if (change.floor()) {
            BigDecimal scaled = change.floorValue().setScale(2, RoundingMode.UNNECESSARY);
            sheet.setFloor(scaled);
            audit.recordOnCommit(prefix + " key=floor value=" + scaled.toPlainString());
        }
        if (change.terms()) {
            sheet.setTerms(change.termsValue());
            audit.recordOnCommit(prefix + " key=terms value=" + change.termsValue());
        }
        change.gradeTerms().forEach((grade, days) -> {
            sheet.setGradeTerms(grade, days);
            audit.recordOnCommit(prefix + " key=terms-" + grade + " value=" + (days == null ? "" : days));
        });
        if (change.latePct()) {
            BigDecimal scaled = change.latePctValue().setScale(2, RoundingMode.UNNECESSARY);
            sheet.setLatePct(scaled);
            audit.recordOnCommit(prefix + " key=late-pct value=" + scaled.toPlainString());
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
            BigDecimal scaled = change.capValue() == null ? null
                    : change.capValue().setScale(2, RoundingMode.UNNECESSARY);
            sheet.setCap(scaled);
            audit.recordOnCommit(prefix + " key=cap value=" + (scaled == null ? "" : scaled.toPlainString()));
        }
        rollup.recordChanges(sheetId, user, before);
        return sheet;
    }

    /** Which settings to save, and their values (a clerk limit of null: no limit; a floor is never null). */
    public record SettingsChange(boolean clerkLimit, BigDecimal clerkLimitValue, boolean floor, BigDecimal floorValue,
                                 boolean terms, Integer termsValue, boolean latePct, BigDecimal latePctValue,
                                 boolean policyDate, LocalDate policyDateValue,
                                 boolean periodNumberingFrom, LocalDate periodNumberingFromValue,
                                 Map<String, Integer> gradeTerms,
                                 boolean cap, BigDecimal capValue) {}
}
