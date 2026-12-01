package net.officefloor.hq.app.periods;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's periods. A period's name is unique on the sheet (409 otherwise), its from-date is on
 * or before its to-date (400 otherwise), and it overlaps no other period on the sheet (409).
 */
@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit) {
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    @Transactional
    public Period add(String sheetId, String user, String name, String fromDate, String toDate) {
        String trimmed = name.strip();
        LocalDate from = fromDate == null || fromDate.isBlank() ? sheets.today(sheetId) : dateOf(fromDate);
        LocalDate to = dateOf(toDate);
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from-date after to-date");
        }
        // the sheet stays locked until this transaction ends, so two periods added at once are
        // checked one after the other and never overlap
        sheets.lock(sheetId);
        for (Period other : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (other.getName().equals(trimmed)) {
                throw nameInUse();
            }
            if (other.overlaps(from, to)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "overlaps period " + other.getName());
            }
        }
        Period added;
        try {
            added = periods.saveAndFlush(new Period(sheetId, trimmed, from, to));
        } catch (DataIntegrityViolationException raced) {
            throw nameInUse();
        }
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + added.getName()
                + " from=" + added.getFrom() + " to=" + added.getTo());
        return added;
    }

    private static LocalDate dateOf(String date) {
        try {
            return LocalDate.parse(date.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "period name already in use");
    }
}
