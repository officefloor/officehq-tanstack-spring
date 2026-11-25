package net.officefloor.hq.app.period;

import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the sheet's today: sets it, then closes the periods the grace days have run out on
 * (see {@link PeriodService#autoClose}), then records the figures the change moved.
 */
@Service
public class TodayService {

    private final SheetService sheets;
    private final PeriodService periods;
    private final RollupService rollup;

    public TodayService(SheetService sheets, PeriodService periods, RollupService rollup) {
        this.sheets = sheets;
        this.periods = periods;
        this.rollup = rollup;
    }

    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        RollupService.Snapshot before = rollup.snapshot(id);
        Sheet sheet = sheets.setTodayOnly(id, today);
        periods.autoClose(id, user);
        rollup.recordChanges(id, user, before);
        return sheet;
    }
}
