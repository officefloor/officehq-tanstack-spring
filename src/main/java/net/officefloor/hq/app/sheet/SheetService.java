package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;

    public SheetService(SheetRepository sheets, RollupService rollup) {
        this.sheets = sheets;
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

    /** Give out the sheet's next claim number; the sheet is locked so two at once never share one. */
    @Transactional
    public long nextClaimNumber(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        long number = sheet.nextClaimNumber();
        sheets.flush();
        return number;
    }

    /** Change the sheet's today; it has no audit line of its own, only the figures it moves. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        RollupService.Snapshot before = rollup.capture(id);
        sheet.setToday(today);
        sheets.flush();
        rollup.record(id, user, before);
        return sheet;
    }
}
