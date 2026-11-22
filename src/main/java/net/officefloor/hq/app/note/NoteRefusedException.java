package net.officefloor.hq.app.note;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A note that may not be added (blank). */
@ResponseStatus(HttpStatus.CONFLICT)
public class NoteRefusedException extends RuntimeException {
    public NoteRefusedException(String message) {
        super(message);
    }
}
