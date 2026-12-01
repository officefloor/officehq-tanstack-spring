package net.officefloor.hq.app.sheet;

import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Loads sheets: a sheet id never used before starts an empty sheet. */
@Service
public class SheetService {

    private final SheetRepository sheets;

    public SheetService(SheetRepository sheets) {
        this.sheets = sheets;
    }

    /** The sheet with this id, made (empty) when it has never been loaded before. */
    public Sheet load(String id) {
        try {
            return sheets.findById(id).orElseGet(() -> sheets.saveAndFlush(new Sheet(id, Instant.now())));
        } catch (DataIntegrityViolationException raced) {
            // another user made it at the same moment: it exists now
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }

}
