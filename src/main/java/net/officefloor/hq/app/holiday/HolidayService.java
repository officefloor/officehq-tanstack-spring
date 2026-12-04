package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's holidays, and counting business days past them. */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public HolidayService(HolidayRepository holidays, SheetService sheets, SheetRepository sheetRows, Audit audit) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's holidays, by date. */
    @Transactional
    public List<Holiday> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return holidays.findBySheetIdOrderByDayAsc(sheetId);
    }

    /** Add a holiday; refused (409) when the date is already on the sheet's list. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate day) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (holidays.existsBySheetIdAndDay(sheetId, day)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday.");
        }
        Holiday saved;
        try {
            saved = holidays.saveAndFlush(new Holiday(sheetId, day));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday.");
        }
        audit.change("HOLIDAY_ADDED", sheetId, user, "date=" + saved.getDay());
        return saved;
    }

    /** The terms-th business day after a date, skipping Saturdays, Sundays and the sheet's holidays. */
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        Set<LocalDate> days = new HashSet<>();
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheetId)) {
            days.add(h.getDay());
        }
        return BusinessDays.after(date, terms, days);
    }
}
