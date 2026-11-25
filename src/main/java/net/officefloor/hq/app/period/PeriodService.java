package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's periods: lists them and adds one. A period's name is unique on the sheet
 * (ignoring case and surrounding spaces), its from-date is on or before its to-date, and it
 * overlaps no other period on the sheet.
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
        sheets.get(sheetId);
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        // Locked, so two periods added at once are checked against each other.
        sheets.lock(sheetId);
        String trimmed = name.strip();
        if (from.isAfter(to)) {
            throw new BadPeriodException("A period's from-date must be on or before its to-date");
        }
        if (!periods.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).isEmpty()) {
            throw new BadPeriodException("The period name '" + trimmed + "' is already in use on sheet " + sheetId);
        }
        if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(from, to))) {
            throw new BadPeriodException("The period overlaps another on sheet " + sheetId);
        }
        Period period = periods.saveAndFlush(new Period(sheetId, trimmed, from, to));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " from=" + period.getFrom() + " to=" + period.getTo());
        return period;
    }
}
