package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's holidays: a list of dates a due-by, fixed at a claim's creation, is moved past. */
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

    /** The sheet's holidays, earliest first. */
    @Transactional(readOnly = true)
    public List<LocalDate> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return holidays.findBySheetIdOrderByDayAsc(sheet).stream().map(Holiday::getDay).toList();
    }

    /** Adds a date to the sheet's holidays, writing HOLIDAY_ADDED; a date already listed is refused. */
    @Transactional
    public Holiday add(String sheet, String user, LocalDate day) {
        sheets.today(sheet); // refuses an unknown sheet
        if (holidays.existsBySheetIdAndDay(sheet, day)) {
            throw new HolidayRefusedException(day + " is already a holiday");
        }
        Holiday saved = holidays.saveAndFlush(new Holiday(sheet, day));
        audit.recordOnCommit("HOLIDAY_ADDED sheet=" + sheet + " by=" + user.strip() + " date=" + day);
        return saved;
    }

    /** {@code day}, or when it is a holiday on the sheet now, the next day that is not. */
    @Transactional(readOnly = true)
    public LocalDate pastHolidays(String sheet, LocalDate day) {
        Set<LocalDate> off = new HashSet<>();
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheet)) {
            off.add(h.getDay());
        }
        LocalDate d = day;
        while (off.contains(d)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
