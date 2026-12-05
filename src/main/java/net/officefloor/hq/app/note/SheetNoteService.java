package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's notes: each dated with the sheet's today when it was added. */
@Service
public class SheetNoteService {

    private final SheetNoteRepository notes;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public SheetNoteService(SheetNoteRepository notes, SheetService sheets, SheetRepository sheetRows, Audit audit) {
        this.notes = notes;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's notes, newest first; under an as-of date only those added on or before it. */
    @Transactional
    public List<SheetNote> list(String sheetId, String user, LocalDate asOf) {
        sheets.load(sheetId, user);
        return notes.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(n -> asOf == null || !n.getAddedOn().isAfter(asOf))
                .toList();
    }

    /** Add a note (trimmed), dated the sheet's today; refused (422) when blank or too long. */
    @Transactional
    public SheetNote add(String sheetId, String user, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A note needs some text.");
        }
        if (t.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The note is too long.");
        }
        sheets.load(sheetId, user);
        Sheet sheet = sheetRows.lockById(sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet."));
        SheetNote saved = notes.saveAndFlush(new SheetNote(sheetId, sheet.getToday(), user, t));
        audit.change("NOTE_ADDED", sheetId, user, "text=" + saved.getText());
        return saved;
    }
}
