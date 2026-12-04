package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loads sheets by id; a sheet never loaded before starts empty. Owns each sheet's "today". */
@Service
public class SheetService {

    private final SheetRepository sheets;

    public SheetService(SheetRepository sheets) {
        this.sheets = sheets;
    }

    /** The sheet with this id, created (empty) the first time the id is loaded. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /**
     * The sheet's today. Every date decision and every default date on a sheet must come from
     * here, never from the real clock.
     */
    @Transactional
    public LocalDate today(String id, String user) {
        return load(id, user).getToday();
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        sheet.setToday(today);
        return sheets.saveAndFlush(sheet);
    }

    /**
     * The sheet's next claim number: 1 for the first, then 2, and so on. Taken under the sheet row's
     * lock, so two claims opened at the same moment get different numbers, and a number taken by a
     * change that is rolled back is handed out again (no gaps).
     */
    @Transactional
    public long nextClaimNumber(String id, String user) {
        load(id, user);
        sheets.advanceClaimNumber(id);
        return sheets.lastClaimNumber(id);
    }

    private Sheet create(String id, String user) {
        try {
            // The only read of the real clock: a new sheet's today starts as the real date.
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
        } catch (DataIntegrityViolationException raced) {
            // Another user loaded the same new id at the same moment: theirs is the sheet.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
