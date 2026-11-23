package net.officefloor.hq.app.sheet;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sheets. Each sheet carries its own "today" ({@link #today(String)}): any feature that decides
 * something by date, or defaults a date, asks for the sheet's today here and never reads the real
 * clock. The real clock is only used once, to start a new sheet's today at the real date.
 */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final Clock clock;
    private final RollupService rollup;

    public SheetService(SheetRepository sheets, RollupService rollup) {
        this.rollup = rollup;
        this.sheets = sheets;
        this.clock = Clock.systemDefaultZone();
    }

    /** Load a sheet by id; an id never used before starts a new, empty sheet. */
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /** The sheet's today: the date every date decision and default date on the sheet uses. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getToday).orElseGet(() -> LocalDate.now(clock));
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        rollup.recordChanges(id, user, before);
        return saved;
    }

    /** Lock the sheet (creating it if new) until the caller's transaction ends. Changes that must
     *  not interleave on one sheet, such as giving out claim numbers, take this lock first. */
    @Transactional
    public Sheet lock(String id, String user) {
        // Lock before anything reads the sheet: a copy read earlier in the transaction would be
        // returned as it was, without the changes committed while this one waited for the lock.
        return sheets.findLockedById(id).orElseGet(() -> {
            create(id, user);
            return sheets.findLockedById(id).orElseThrow();
        });
    }

    /** Give out the sheet's next claim number: 1 first, then 2, and so on, with no gaps. The sheet
     *  stays locked until the caller's transaction ends, so two claims opened at once never share
     *  a number. */
    @Transactional
    public long nextClaimNumber(String id, String user) {
        Sheet sheet = lock(id, user);
        long number = sheet.nextClaimNumber();
        sheets.saveAndFlush(sheet);
        return number;
    }

    private Sheet create(String id, String user) {
        try {
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(clock), LocalDate.now(clock)));
        } catch (DataIntegrityViolationException raced) {
            // another user created it at the same moment
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
