package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's notes: listing them (newest first) and adding one. */
@Service
public class SheetNoteService {

    private final SheetNoteRepository notes;
    private final SheetService sheets;
    private final Audit audit;

    public SheetNoteService(SheetNoteRepository notes, SheetService sheets, Audit audit) {
        this.notes = notes;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's notes newest first; under an as-of date, only those added while the sheet's
     *  today was on or before it. */
    @Transactional
    public List<SheetNote> list(String sheetId, String user, LocalDate asOf) {
        sheets.load(sheetId, user);
        return notes.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(n -> asOf == null || !n.getAddedOn().isAfter(asOf))
                .toList();
    }

    /** Adds a note (trimmed), stamped with the sheet's today; refused (400) when blank. */
    @Transactional
    public SheetNote add(String sheetId, String user, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a note must not be blank");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        SheetNote saved = notes.saveAndFlush(new SheetNote(sheetId, sheet.getToday(), user, t));
        audit.recordChange("NOTE_ADDED sheet=" + sheetId + " by=" + user + " text=" + saved.getText());
        return saved;
    }
}
