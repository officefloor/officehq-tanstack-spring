package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a sheet by id, starting an empty one the first time an id is used, and keeps the sheet's
 * today. Any feature that needs "today" (a decision that depends on the date, or a default date)
 * asks {@link #today(String)}, never the real clock.
 */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;

    public SheetService(SheetRepository sheets, RollupService rollup) {
        this.sheets = sheets;
        this.rollup = rollup;
    }

    public Sheet load(String id, String user) {
        try {
            return loadOrCreate(id, user);
        } catch (DataIntegrityViolationException raced) {
            // Another user started the same sheet at the same moment: theirs is the sheet.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }

    private Sheet loadOrCreate(String id, String user) {
        return sheets.findById(id).orElseGet(() -> sheets.saveAndFlush(new Sheet(id, user)));
    }

    /** The sheet's today; a sheet never loaded has none. */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return get(id).getToday();
    }

    @Transactional(readOnly = true)
    public Sheet get(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /**
     * Gives out the sheet's next claim number. The sheet stays locked until the calling transaction
     * ends, so two claims opened at the same moment get consecutive numbers.
     */
    @Transactional
    public long takeClaimNumber(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        return sheet.takeClaimNumber();
    }

    /** Locks the sheet until the calling transaction ends. */
    @Transactional
    public void lock(String id) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = get(id);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setToday(today);
        sheets.flush();
        rollup.recordChanges(id, user, before);
        return sheet;
    }
}
