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
    public List<Period> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return periods.findBySheetIdOrderByFromAsc(sheet);
    }

    /** The period whose dates contain the date, or null. */
    public static Period of(List<Period> periods, LocalDate date) {
        for (Period p : periods) {
            if (p.contains(date)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Adds a period (a null from-date is the sheet's today); refused when the name is taken on the sheet, the to-date is before the
     * from-date, or it shares a day with another period. Writes PERIOD_ADDED.
     */
    @Transactional
    public Period add(String sheet, String user, String name, LocalDate fromDate, LocalDate to) {
        sheets.lock(sheet);
        LocalDate from = fromDate != null ? fromDate : sheets.today(sheet);
        String n = name.strip();
        if (to.isBefore(from)) {
            throw new PeriodRefusedException("The to-date is before the from-date");
        }
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheet)) {
            if (p.getName().equals(n)) {
                throw new PeriodRefusedException("The name " + n + " is already in use");
            }
            if (p.overlaps(from, to)) {
                throw new PeriodRefusedException("The period overlaps " + p.getName());
            }
        }
        Period period = periods.saveAndFlush(new Period(sheet, n, from, to));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheet + " by=" + user.strip() + " period=" + n + " from="
                + from + " to=" + to);
        return period;
    }

    /** The closed period whose dates contain the date, or null. */
    @Transactional(readOnly = true)
    public Period closedOn(String sheet, LocalDate date) {
        Period p = of(periods.findBySheetIdOrderByFromAsc(sheet), date);
        return p != null && p.isClosed() ? p : null;
    }

    /** Refuses a change to a claim dated inside a closed period. */
    public void requireOpen(String sheet, LocalDate date) {
        Period p = closedOn(sheet, date);
        if (p != null) {
            throw new PeriodClosedException(p.getName());
        }
    }

    /** The sheet's period of that name; refused when there is none. */
    public Period require(String sheet, String name) {
        return periods.findBySheetIdOrderByFromAsc(sheet).stream().filter(p -> p.getName().equals(name))
                .findFirst().orElseThrow(() -> new PeriodRefusedException("No period " + name));
    }
}
