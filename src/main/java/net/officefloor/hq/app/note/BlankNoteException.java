package net.officefloor.hq.app.note;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A note with no text. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BlankNoteException extends RuntimeException {
    public BlankNoteException(String message) {
        super(message);
    }
}
