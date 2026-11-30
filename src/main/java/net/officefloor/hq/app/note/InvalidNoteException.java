package net.officefloor.hq.app.note;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A note that cannot be added to the sheet: a blank one. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidNoteException extends RuntimeException {

    public InvalidNoteException(String message) {
        super(message);
    }
}
