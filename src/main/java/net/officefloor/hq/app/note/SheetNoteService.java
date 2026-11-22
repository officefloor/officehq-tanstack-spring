package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's notes. */
@Service
public class SheetNoteService {

    /** A note as listed. */
    public record NoteView(Long id, LocalDate addedOn, String user, String text) {
        static NoteView of(SheetNote n) {
            return new NoteView(n.getId(), n.getAddedOn(), n.getAddedBy(), n.getText());
        }
    }

    private final SheetNoteRepository notes;
    private final SheetService sheets;
    private final Audit audit;

    public SheetNoteService(SheetNoteRepository notes, SheetService sheets, Audit audit) {
        this.notes = notes;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * The sheet's notes, newest first; as of a date (non-null), only those added while the sheet's
     * today was on or before it.
     */
    @Transactional(readOnly = true)
    public List<NoteView> list(String sheet, LocalDate asOf) {
        sheets.today(sheet); // refuses an unknown sheet
        List<SheetNote> found = asOf == null ? notes.findBySheetIdOrderByIdDesc(sheet)
                : notes.findAddedOnOrBefore(sheet, asOf);
        return found.stream().map(NoteView::of).toList();
    }

    /** Adds a note (spaces around it removed) on the sheet's today, writing NOTE_ADDED; a blank one is refused. */
    @Transactional
    public SheetNote add(String sheet, String user, String text) {
        LocalDate today = sheets.today(sheet); // refuses an unknown sheet
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            throw new NoteRefusedException("A note may not be blank");
        }
        String by = user.strip();
        SheetNote saved = notes.saveAndFlush(new SheetNote(sheet, by, today, t));
        audit.recordOnCommit("NOTE_ADDED sheet=" + sheet + " by=" + by + " text=" + t);
        return saved;
    }
}
