package net.officefloor.hq.app.notes;

import net.officefloor.hq.app.audit.SheetChange;

/** A note added to a sheet: its text. */
public record NoteChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static NoteChanged added(String user, Note n) {
        return new NoteChanged("NOTE_ADDED", n.getSheetId(), user, "text=" + n.getText());
    }
}
