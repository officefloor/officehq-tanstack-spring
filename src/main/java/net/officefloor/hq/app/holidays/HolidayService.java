package net.officefloor.hq.app.holidays;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's holidays. A date already on the list is refused (409), a bad date 400. A claim's
 * due-by, fixed when it is created, counts business days past the weekends and the holidays on the
 * sheet then ({@link #businessDaysAfter}); a holiday added later leaves existing due-by dates as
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

    @Transactional(readOnly = true)
    public List<HolidayView> views(String sheetId) {
        return holidays.findBySheetIdOrderByDayAsc(sheetId).stream().map(HolidayView::of).toList();
    }

    @Transactional
    public Holiday add(String sheetId, String user, String date) {
        LocalDate day;
        try {
            day = LocalDate.parse(date.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad date");
        }
        // the sheet stays locked until this transaction ends, so the same date added twice at once
        // is checked one after the other
        sheets.lock(sheetId);
        if (holidays.existsBySheetIdAndDay(sheetId, day)) {
            throw alreadyListed();
        }
        Holiday added;
        try {
            added = holidays.saveAndFlush(new Holiday(sheetId, day));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyListed();
        }
        audit.recordOnCommit("HOLIDAY_ADDED sheet=" + sheetId + " by=" + user + " date=" + added.getDay());
        return added;
    }

    /**
     * The {@code days}-th business day after the date: counting forward from the day after it,
     * skipping every Saturday, Sunday and holiday on the sheet; the date itself for 0 days.
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int days) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDayAsc(sheetId).stream()
                .map(Holiday::getDay).collect(Collectors.toSet());
        return businessDaysAfter(off, date, days);
    }

    /** The {@code days}-th business day after the date, skipping weekends and the given holidays. */
    public static LocalDate businessDaysAfter(Set<LocalDate> holidays, LocalDate date, int days) {
        LocalDate d = date;
        int left = days;
        while (left > 0) {
            d = d.plusDays(1);
            if (isBusinessDay(holidays, d)) {
                left--;
            }
        }
        return d;
    }

    /** Whether the day is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(Set<LocalDate> holidays, LocalDate day) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(day);
    }

    private static ResponseStatusException alreadyListed() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "date already a holiday");
    }
}
