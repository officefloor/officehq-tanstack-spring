package net.officefloor.hq.app.period;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public PeriodService(PeriodRepository periods, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events) {
        this.periods = periods;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.get(sheetId);
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /**
     * Add a period; a missing from-date takes the sheet's today. Refused when the name is already used
     * on the sheet, the to-date is before the from-date, or it overlaps another period.
     */
    @Transactional
    public Period add(String sheetId, String name, LocalDate from, LocalDate to, String user) {
        // Lock the sheet so two periods added at once cannot both pass the overlap check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        LocalDate start = from != null ? from : sheet.getToday();
        String trimmed = name.strip();
        if (start == null || to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's to-date cannot be before its from-date");
        }
        if (!periods.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Period name already in use");
        }
        if (periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Periods cannot overlap");
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, trimmed, start, to));
        events.publishEvent(new AuditEvent("PERIOD_ADDED", sheetId, user.strip(),
                "period=" + saved.getName(), "from=" + saved.getFromDate(), "to=" + saved.getToDate()));
        return saved;
    }
}
