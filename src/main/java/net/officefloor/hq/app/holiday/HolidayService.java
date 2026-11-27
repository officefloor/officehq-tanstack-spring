package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's holidays. A claim's due-by, when fixed at creation, is moved past them: a due-by on a
 * holiday becomes the next day that is not one. Adding a holiday leaves due-by dates already fixed as
 * they are.
 */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final Audit audit;

    public HolidayService(HolidayRepository holidays, SheetService sheets, Audit audit) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** A sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday to the sheet; a date already on the list is refused (409). */
    @Transactional
    public Holiday add(String sheetId, LocalDate date, String by) {
        sheets.load(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, date + " is already a holiday");
        }
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        audit.change("HOLIDAY_ADDED", sheetId, by, "date", date);
        return saved;
    }

    /** The date, or when it is a holiday on the sheet now, the next day that is not one. */
    @Transactional(readOnly = true)
    public LocalDate pastHolidays(String sheetId, LocalDate date) {
        Set<LocalDate> on = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        LocalDate d = date;
        while (on.contains(d)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
