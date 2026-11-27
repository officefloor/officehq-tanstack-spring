package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final Audit audit;

    public SheetService(SheetRepository sheets, Audit audit) {
        this.sheets = sheets;
        this.audit = audit;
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
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.record("sheet.today sheet=" + id + " by=" + by + " today=" + today);
        return saved;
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
