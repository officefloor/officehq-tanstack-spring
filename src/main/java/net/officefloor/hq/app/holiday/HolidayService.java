package net.officefloor.hq.app.holiday;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public HolidayService(HolidayRepository holidays, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        sheets.get(sheetId);
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday to the sheet; a date already on its list is refused. */
    @Transactional
    public Holiday add(String sheetId, LocalDate date, String user) {
        // Lock the sheet so the same date added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday");
        }
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        events.publishEvent(new AuditEvent("HOLIDAY_ADDED", sheetId, user.strip(), "date=" + saved.getDate()));
        return saved;
    }

    /** The date moved past the sheet's holidays: itself unless a holiday, else the next day that is not. */
    @Transactional(readOnly = true)
    public LocalDate pastHolidays(String sheetId, LocalDate date) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        LocalDate d = date;
        while (days.contains(d)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
