package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's holidays: dates a due-by, counted in business days at a claim's creation, skips. */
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

    /**
     * The {@code terms}-th business day after {@code date}: counting forward from the day after it,
     * skipping every Saturday, Sunday and holiday on the sheet now. Terms of 0 (or less) give the date
     * itself.
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheet, LocalDate date, int terms) {
        Set<LocalDate> off = new HashSet<>();
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheet)) {
            off.add(h.getDay());
        }
        return businessDaysAfter(date, terms, off);
    }

    /** The {@code terms}-th day after {@code date} that is neither a weekend day nor in {@code off}. */
    public static LocalDate businessDaysAfter(LocalDate date, int terms, Set<LocalDate> off) {
        LocalDate d = date;
        for (int left = terms; left > 0; ) {
            d = d.plusDays(1);
            if (isBusinessDay(d, off)) {
                left--;
            }
        }
        return d;
    }

    /** Whether {@code day} is neither a Saturday, a Sunday nor in {@code off}. */
    public static boolean isBusinessDay(LocalDate day, Set<LocalDate> off) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !off.contains(day);
    }
}
