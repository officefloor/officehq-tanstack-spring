package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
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

    /** The `days`-th business day after the date: counting forward from the day after it, skipping
     *  every Saturday, Sunday and holiday on the sheet (now); the date itself when `days` is 0. */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int days) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        return businessDaysAfter(date, days, off);
    }

    /** The `days`-th day after the date that is neither a Saturday, a Sunday nor one of the holidays. */
    public static LocalDate businessDaysAfter(LocalDate date, int days, Set<LocalDate> holidays) {
        LocalDate d = date;
        for (int left = days; left > 0; ) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) {
                left--;
            }
        }
        return d;
    }

    /** Whether the day is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(LocalDate d, Set<LocalDate> holidays) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
