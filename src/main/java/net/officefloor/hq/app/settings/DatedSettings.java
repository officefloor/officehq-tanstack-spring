package net.officefloor.hq.app.settings;

import java.time.LocalDate;
import java.util.Optional;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The values of the dated settings in force on a date: the one recorded with the latest from-date on or before it;
 *  before every from-date, none (the caller takes the sheet's starting value, if the key has one). */
@Component
public class DatedSettings {

    private final DatedSettingRepository dated;
    private final SheetRepository sheets;

    public DatedSettings(DatedSettingRepository dated, SheetRepository sheets) {
        this.dated = dated;
        this.sheets = sheets;
    }

    /** The key's value in force on {@code date}; empty when blank or nothing is recorded on or before it. */
    @Transactional(readOnly = true)
    public Optional<String> on(String sheetId, String key, LocalDate date) {
        return dated.findFirstBySheetIdAndKeyAndFromDateLessThanEqualOrderByFromDateDesc(sheetId, key, date)
                .map(DatedSetting::getValue).filter(v -> !v.isBlank());
    }

    /** The key's value in force on the sheet's today. */
    @Transactional(readOnly = true)
    public Optional<String> today(String sheetId, String key) {
        return on(sheetId, key, todayOf(sheetId));
    }

    /** The sheet's today. */
    public LocalDate todayOf(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getToday).orElseGet(LocalDate::now);
    }
}
