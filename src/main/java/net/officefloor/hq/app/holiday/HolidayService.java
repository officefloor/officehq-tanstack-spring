package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public HolidayService(HolidayRepository holidays, SheetService sheets, ViewerGuard viewers, Audit audit) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday; a date already on the list is refused. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new DuplicateHolidayException(sheetId, date);
        }
        Holiday holiday;
        try {
            holiday = holidays.saveAndFlush(new Holiday(sheetId, date));
        } catch (DataIntegrityViolationException raced) {
            throw new DuplicateHolidayException(sheetId, date);
        }
        audit.change("HOLIDAY_ADDED", sheetId, user, "date=" + date);
        return holiday;
    }

    /** The date itself, or when it is a holiday on the sheet, the next day that is not one. */
    @Transactional(readOnly = true)
    public LocalDate pastHolidays(String sheetId, LocalDate date) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        LocalDate d = date;
        while (days.contains(d)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
