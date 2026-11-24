package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;

    public SheetService(SheetRepository sheets) {
        this.sheets = sheets;
    }

    /** The sheet with this id as the store holds it now; a never-loaded id starts an empty sheet. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /**
     * The sheet's today. Every decision that depends on the date, and every default date, must use
     * this — never the real clock.
     */
    @Transactional
    public LocalDate today(String id, String user) {
        return load(id, user).getToday();
    }

    /**
     * Gives out the sheet's next claim number: 1 for the first, then 2, and so on, with no gaps.
     * The sheet row stays locked until the caller's transaction ends, so two users opening claims
     * at once take different numbers.
     */
    @Transactional
    public long takeClaimNumber(String id, String user) {
        load(id, user);
        sheets.advanceClaimNumber(id);
        return sheets.lastClaimNumber(id);
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        sheet.setToday(today);
        return sheets.saveAndFlush(sheet);
    }

    private Sheet create(String id, String user) {
        try {
            // The only place the real clock is read: a new sheet's today starts as the real date.
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
        } catch (DataIntegrityViolationException raced) {
            // Another user loaded the same new id at the same moment.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
