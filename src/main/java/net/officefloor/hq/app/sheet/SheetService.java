package net.officefloor.hq.app.sheet;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Loads a sheet by id, starting an empty one the first time an id is used. */
@Service
public class SheetService {

    private final SheetRepository sheets;

    public SheetService(SheetRepository sheets) {
        this.sheets = sheets;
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
}
