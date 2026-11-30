package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    /** The sheet's periods, by from-date. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    /** Add a period (a null from-date is the sheet's today); refused when its name is taken, its dates are reversed or it overlaps another. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        LocalDate today = sheets.today(sheetId);
        if (from == null) {
            from = today;
        }
        if (to.isBefore(from)) {
            throw new InvalidPeriodException("A period's to-date cannot be before its from-date");
        }
        if (periods.findBySheetIdAndNameKey(sheetId, Period.keyOf(name)).isPresent()) {
            throw new InvalidPeriodException("The period name " + name.trim() + " is already in use");
        }
        for (Period other : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (other.overlaps(from, to)) {
                throw new InvalidPeriodException("The period overlaps " + other.getName());
            }
        }
        Period period = periods.saveAndFlush(new Period(sheetId, name, from, to));
        audit.change("PERIOD_ADDED", sheetId, user, "period=" + period.getName(),
                "from=" + period.getFrom(), "to=" + period.getTo());
        return period;
    }
}
