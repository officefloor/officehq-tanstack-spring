package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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

    @Transactional
    public List<Period> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /** Adds a period from the from-date (null: the sheet's today) to the to-date, both inclusive.
     *  Refused when the name is taken on the sheet, the dates are reversed, or it overlaps another. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        // Holds the sheet row until the transaction ends, so two users adding periods at once
        // cannot both pass the overlap check.
        sheets.lock(sheetId, user);
        String trimmed = name.strip();
        LocalDate start = from != null ? from : sheets.today(sheetId, user);
        if (start.isAfter(to)) {
            throw refused("a period's from-date must be on or before its to-date");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is already on the sheet");
        }
        if (periods.overlaps(sheetId, start, to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period overlaps another");
        }
        Period saved;
        try {
            saved = periods.saveAndFlush(new Period(sheetId, trimmed, start, to));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period added meanwhile; try again");
        }
        audit.recordChange("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
        return saved;
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
