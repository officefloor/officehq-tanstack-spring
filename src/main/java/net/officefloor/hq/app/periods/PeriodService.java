package net.officefloor.hq.app.periods;

import java.time.LocalDate;
import java.util.List;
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
    private final ApplicationEventPublisher events;

    public PeriodService(PeriodRepository periods, SheetService sheets, ApplicationEventPublisher events) {
        this.periods = periods;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's periods, by from-date. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    /** Add a period; refused (409, nothing written) when its name is taken on the sheet, its to-date is before
     *  its from-date, or it shares a day with another period of the sheet. A null from-date takes the sheet's today. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        sheets.load(sheetId, user);
        // periods of a sheet are added one at a time, so two overlapping ones cannot both pass the check
        sheets.lock(sheetId);
        LocalDate start = from == null ? sheets.today(sheetId) : from;
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a period cannot end before it starts");
        }
        if (periods.existsBySheetIdAndName(sheetId, name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is already on the sheet");
        }
        if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period overlaps another");
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, name, start, to));
        events.publishEvent(PeriodChanged.added(user, saved));
        return saved;
    }
}
