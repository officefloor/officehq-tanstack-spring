package net.officefloor.hq.app.note;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's notes, each stamped with the sheet's today and the user who added it. The as-of
 * view shows the notes added while the sheet's today was on or before its date (the sheet's history
 * keeps this table like any other).
 */
@Service
public class NoteService {

    private final NoteRepository notes;
    private final SheetService sheets;
    private final Audit audit;

    public NoteService(NoteRepository notes, SheetService sheets, Audit audit) {
        this.notes = notes;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Note> list(String sheetId) {
        sheets.get(sheetId);
        return notes.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Adds a note; a blank one is refused (400). */
    @Transactional
    public Note add(String sheetId, String user, String text) {
        sheets.lock(sheetId);
        String body = text == null ? "" : text.strip();
        if (body.isEmpty()) {
            throw new BlankNoteException("A note must have some text");
        }
        String by = user.strip();
        Note saved = notes.saveAndFlush(new Note(sheetId, sheets.today(sheetId), by, body));
        audit.recordOnCommit("NOTE_ADDED sheet=" + sheetId + " by=" + by + " text=" + body);
        return saved;
    }
}
