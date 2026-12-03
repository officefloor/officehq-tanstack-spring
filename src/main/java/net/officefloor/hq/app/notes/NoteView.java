package net.officefloor.hq.app.notes;

import java.time.LocalDate;

/** A note as the screen sees it. */
public record NoteView(long id, LocalDate day, String user, String text) {

    static NoteView of(Note note) {
        return new NoteView(note.getId(), note.getDay(), note.getAddedBy(), note.getText());
    }
}
