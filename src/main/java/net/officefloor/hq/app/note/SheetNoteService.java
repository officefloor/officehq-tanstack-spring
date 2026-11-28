package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.history.AsOfContext;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's notes. A note is a text (trimmed, not blank) stamped with who added it and the sheet's
 * today then. Listed newest first; under an as-of date only the notes added while the sheet's today
 * was on or before that date. (Notes are not part of the as-of restore of the sheet's tables: they are
 * picked by the date they carry.)
 */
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

    /** The sheet's notes, newest first (under an as-of date, those added on or before it). */
    @Transactional(readOnly = true)
    public List<SheetNote> list(String sheetId) {
        Optional<LocalDate> asOf = AsOfContext.current();
        return notes.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(n -> asOf.isEmpty() || !n.getAddedOn().isAfter(asOf.get()))
                .toList();
    }

    /** Add a note (text trimmed); a blank one is refused (409). */
    @Transactional
    public SheetNote add(String sheetId, String text, String by) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a note needs a text");
        }
        sheets.load(sheetId);
        SheetNote saved = notes.saveAndFlush(new SheetNote(sheetId, t, by, sheets.today(sheetId)));
        audit.change("NOTE_ADDED", sheetId, by, "text", t);
        return saved;
    }
}
