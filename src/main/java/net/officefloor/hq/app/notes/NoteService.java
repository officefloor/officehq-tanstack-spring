package net.officefloor.hq.app.notes;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.asof.AsOfFilter;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's notes, newest first. Each is kept with the sheet's today when it was added; shown
 * as of a date, only the notes added while the sheet's today was on or before it are listed. A
 * blank note is refused (400).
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
    public List<NoteView> views(String sheetId) {
        LocalDate asOf = AsOfFilter.currentDay();
        return notes.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(n -> asOf == null || !n.getDay().isAfter(asOf))
                .map(NoteView::of)
                .toList();
    }

    @Transactional
    public Note add(String sheetId, String user, String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a note cannot be blank");
        }
        Sheet sheet = sheets.lock(sheetId);
        Note added = notes.saveAndFlush(new Note(sheetId, sheet.getToday(), user, t));
        audit.recordOnCommit("NOTE_ADDED sheet=" + sheetId + " by=" + user + " text=" + added.getText());
        return added;
    }
}
