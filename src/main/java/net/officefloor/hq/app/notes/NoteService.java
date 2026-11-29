package net.officefloor.hq.app.notes;

import java.util.List;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NoteService {

    private final NoteRepository notes;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public NoteService(NoteRepository notes, SheetService sheets, ApplicationEventPublisher events) {
        this.notes = notes;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's notes, newest first. */
    @Transactional(readOnly = true)
    public List<Note> list(String sheetId) {
        return notes.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a note (trimmed) dated the sheet's today; a blank one is refused (400, nothing written). */
    @Transactional
    public Note add(String sheetId, String user, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a note needs text");
        Sheet sheet = sheets.load(sheetId, user);
        Note saved = notes.saveAndFlush(new Note(sheetId, sheet.getToday(), user, t));
        events.publishEvent(NoteChanged.added(user, saved));
        return saved;
    }
}
