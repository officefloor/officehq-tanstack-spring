package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The periods on each sheet. */
@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public PeriodService(PeriodRepository periods, SheetService sheets, SheetRepository sheetRows, Audit audit) {
        this.periods = periods;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's periods, by from-date. */
    @Transactional
    public List<Period> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return periods.findBySheetIdOrderByFromAscIdAsc(sheetId);
    }

    /**
     * Add a period. Refused (400) when the to-date is before the from-date, (409) when the name is
     * already used on the sheet or the dates overlap another period.
     */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        String n = name.trim();
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's to-date is on or after its from-date.");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A period with this name is already on the sheet.");
        }
        if (periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream().anyMatch(p -> p.overlaps(from, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A period may not overlap another period.");
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, n, from, to));
        audit.change("PERIOD_ADDED", sheetId, user, "period=" + saved.getName(), "from=" + saved.getFrom(),
                "to=" + saved.getTo());
        return saved;
    }
}
