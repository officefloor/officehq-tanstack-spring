package net.officefloor.hq.app.note;

import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SheetNoteService {

    private final SheetNoteRepository notes;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public SheetNoteService(SheetNoteRepository notes, SheetService sheets, ApplicationEventPublisher events) {
        this.notes = notes;
        this.sheets = sheets;
        this.events = events;
    }

    /**
     * The sheet's notes, newest first. Shown as of a date (see the as-of filter), only the notes added
     * while the sheet's today was on or before that date are in the store.
     */
    @Transactional(readOnly = true)
    public List<SheetNote> list(String sheetId) {
        sheets.get(sheetId);
        return notes.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a note (trimmed) to the sheet, dated the sheet's today; a blank one is refused. */
    @Transactional
    public SheetNote add(String sheetId, String text, String user) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note cannot be blank");
        }
        Sheet sheet = sheets.get(sheetId);
        String by = user.strip();
        SheetNote saved = notes.saveAndFlush(new SheetNote(sheetId, trimmed, by, sheet.getToday()));
        events.publishEvent(new AuditEvent("NOTE_ADDED", sheetId, by, "text=" + trimmed));
        return saved;
    }
}
