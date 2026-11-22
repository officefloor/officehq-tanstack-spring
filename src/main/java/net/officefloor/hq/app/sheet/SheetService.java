package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.person.Grade;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final DatedSettingRepository dated;

    public SheetService(SheetRepository sheets, DatedSettingRepository dated) {
        this.sheets = sheets;
        this.dated = dated;
    }

    /** Loads the sheet with this id, starting an empty one if it was never loaded before. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user));
            } catch (DataIntegrityViolationException raced) {
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /**
     * The sheet's today. Every date-dependent decision and default date in the app uses this,
     * never the real clock.
     */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's dated settings (clerk limit, floor, terms, grade terms, late percent, cap). */
    @Transactional(readOnly = true)
    public DatedSettings settings(String id) {
        today(id); // refuses an unknown sheet
        return new DatedSettings(dated.findBySheetIdOrderByFromAsc(id));
    }

    /**
     * Records a dated setting's value (null: blank) from the date, keeping the values already
     * recorded; a value already recorded from that date is replaced.
     */
    @Transactional
    public void record(String id, String key, LocalDate from, String value) {
        today(id);
        DatedSetting s = dated.findBySheetIdAndKeyAndFrom(id, key, from).orElse(null);
        if (s == null) {
            dated.saveAndFlush(new DatedSetting(id, key, from, value));
        } else {
            s.setValue(value);
            dated.flush();
        }
    }

    /** The floor in force on the date: the least a claim of that date's live due can be. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String id, LocalDate on) {
        return settings(id).floorOn(on);
    }

    /** The cap in force on the sheet's today: the most a person's due-total can be; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String id) {
        return settings(id).capOn(today(id));
    }

    /** The proof threshold in force on the date; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String id, LocalDate on) {
        return settings(id).proofThresholdOn(on);
    }

    /** The clerk limit in force on the sheet's today; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String id) {
        return settings(id).clerkLimitOn(today(id));
    }

    /** The terms in force on the date for the grade: its own when in force, else the sheet's. */
    @Transactional(readOnly = true)
    public int terms(String id, Grade grade, LocalDate on) {
        return settings(id).termsOn(grade, on);
    }

    /** The late percent in force on the date: charged on an overdue claim's figure for every full 30 days overdue. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String id, LocalDate on) {
        return settings(id).latePctOn(on);
    }

    /** The sheet's policy date in force: the one set, else the sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String id) {
        return sheets.findById(id).map(Sheet::policyDateInForce).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /**
     * Gives out the sheet's next claim number: 1, 2, ... with no gaps and never reused. The sheet's
     * row stays locked until the calling transaction ends, so claims opened at once get different
     * numbers.
     */
    @Transactional
    public int nextClaimNumber(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        return sheet.nextClaimNumber();
    }

    /** Whether a claim opened now is numbered within its period (the setting is a date and today is on or after it). */
    @Transactional(readOnly = true)
    public boolean numbersByPeriod(String id) {
        return sheets.findById(id).map(Sheet::numbersByPeriod).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's grace days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer graceDays(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getGraceDays();
    }

    /** Locks the sheet's row until the calling transaction ends; refuses an unknown sheet. */
    @Transactional
    public void lock(String id) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Changes the sheet's today. */
    @Transactional
    public Sheet setToday(String id, LocalDate today) {
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (sheet.isArchived()) {
            throw new SheetArchivedException(id);
        }
        sheet.setToday(today);
        return sheet;
    }

    /** Whether the sheet is archived; false for a sheet never loaded. */
    @Transactional(readOnly = true)
    public boolean archived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Refuses a change on an archived sheet. */
    @Transactional(readOnly = true)
    public void requireNotArchived(String id) {
        if (archived(id)) {
            throw new SheetArchivedException(id);
        }
    }

    /** Archives the sheet (the caller checks who may). */
    @Transactional
    public Sheet archive(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (sheet.isArchived()) {
            throw new SheetArchivedException(id);
        }
        sheet.archive();
        return sheet;
    }
}
