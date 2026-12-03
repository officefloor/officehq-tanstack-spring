package net.officefloor.hq.app.notes;

/** The note entry: its text (trimmed; blank is refused). */
public record NoteRequest(String text) {
}
