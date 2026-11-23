package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The notes on each sheet. */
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

    /** The sheet's notes, newest first; with a day, only those added while its today was on or before it. */
    @Transactional(readOnly = true)
    public List<Note> list(String sheetId, LocalDate day) {
        return day == null ? notes.findBySheetIdOrderByIdDesc(sheetId)
                : notes.findBySheetIdAndAddedOnLessThanEqualOrderByIdDesc(sheetId, day);
    }

    /** Add a note, stamped with the sheet's today; a blank note is refused. Audited as NOTE_ADDED. */
    @Transactional
    public Note add(String sheetId, String user, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note needs text");
        }
        sheets.lock(sheetId, user);
        Note saved = notes.saveAndFlush(new Note(sheetId, sheets.today(sheetId), user, t));
        audit.recordOnCommit("NOTE_ADDED sheet=" + sheetId + " by=" + user + " text=" + t);
        return saved;
    }
}
