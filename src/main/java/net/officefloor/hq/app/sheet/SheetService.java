package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.access.ViewerGuard;
import java.time.LocalDate;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.period.PeriodService;
import org.springframework.context.annotation.Lazy;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final PeriodRepository periods;
    private final ClaimSequenceRepository sequences;

    private final ViewerGuard viewers;
    /** Lazy: the period service itself uses this one. */
    private final PeriodService periodService;

    public SheetService(SheetRepository sheets, RollupService rollup, PeriodRepository periods,
            ClaimSequenceRepository sequences, ViewerGuard viewers, @Lazy PeriodService periodService) {
        this.periodService = periodService;
        this.viewers = viewers;
        this.sheets = sheets;
        this.periods = periods;
        this.sequences = sequences;
        this.rollup = rollup;
    }

    /** Load a sheet by id; an id never used before starts a new, empty sheet. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user));
            } catch (DataIntegrityViolationException raced) {
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /** The sheet's today: the date every date decision and default date on this sheet uses. */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Give out the next number for a claim dated `claimDate` being opened: the sheet-wide number,
     *  or while the sheet numbers by period, "<period name>-<n>" in the period the date falls in
     *  ("X-<n>" when in none). The sheet is locked so two at once never share one. */
    @Transactional
    public String nextClaimNumber(String id, LocalDate claimDate) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        String number;
        if (sheet.numbersByPeriod()) {
            Period period = periods.findBySheetIdOrderByFromAsc(id).stream()
                    .filter(p -> p.contains(claimDate)).findFirst().orElse(null);
            Long periodId = period == null ? null : period.getId();
            ClaimSequence sequence = sequences.findBySheetIdAndPeriodId(id, periodId)
                    .orElseGet(() -> sequences.save(new ClaimSequence(id, periodId)));
            number = (period == null ? "X" : period.getName()) + "-" + sequence.next();
            sequences.flush();
        } else {
            number = Long.toString(sheet.nextClaimNumber());
        }
        sheets.flush();
        return number;
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String id) {
        return sheets.findById(id).map(Sheet::getPeriodNumberingFrom)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Change the sheet's today; it has no audit line of its own, only the periods its grace days
     *  close and then the figures it moves. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        viewers.requireEditor(id, user);
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        RollupService.Snapshot before = rollup.capture(id);
        sheet.setToday(today);
        sheets.flush();
        periodService.autoClose(id, user, sheet.getGraceDays());
        rollup.record(id, user, before);
        return sheet;
    }
}
