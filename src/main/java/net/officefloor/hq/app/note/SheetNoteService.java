package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetNoteService {

    private final SheetNoteRepository notes;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public SheetNoteService(SheetNoteRepository notes, SheetService sheets, ViewerGuard viewers, Audit audit) {
        this.notes = notes;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's notes, newest first; as of a date (when given) only those added while the sheet's
     *  today was on or before it. */
    @Transactional(readOnly = true)
    public List<SheetNote> list(String sheetId, LocalDate asOf) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return notes.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(n -> asOf == null || !n.getAddedOn().isAfter(asOf))
                .toList();
    }

    /** Add a note (trimmed), dated the sheet's today; a blank one is refused. */
    @Transactional
    public SheetNote add(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new InvalidNoteException("A note cannot be blank");
        }
        SheetNote note = notes.save(new SheetNote(sheetId, today, user, t));
        audit.change("NOTE_ADDED", sheetId, user, "text=" + t);
        return note;
    }
}
