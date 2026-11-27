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
        this.rollup = rollup;
        this.sheets = sheets;
    }

    /** Load a sheet by id; an id never used before starts an empty sheet. */
    public Sheet load(String id) {
        return sheets.findById(id).orElseGet(() -> create(id));
    }

    /**
     * The sheet's today. Every date-dependent decision and every default date on a sheet comes from
     * here, never from the real clock.
     */
    public LocalDate today(String sheetId) {
        return load(sheetId).getToday();
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, LocalDate today, String by) {
        Sheet sheet = load(id);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        rollup.report(id, by, before);
        return saved;
    }

    /**
     * Give out the next claim number on a sheet: 1, 2, ... with no gaps and never reused. The sheet
     * row is locked until the caller's transaction ends, so users opening claims at the same moment
     * each get their own number.
     */
    @Transactional
    public long nextClaimNumber(String id) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        long number = sheet.takeNextClaimNumber();
        sheets.saveAndFlush(sheet);
        return number;
    }

    private Sheet create(String id) {
        try {
            return sheets.saveAndFlush(new Sheet(id));
        } catch (DataIntegrityViolationException raced) {
            // another user created it at the same moment
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
