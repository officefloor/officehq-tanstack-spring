package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An open refused: the claim's due is above the note threshold on its date and its note is empty. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class NoteRequiredException extends RuntimeException {
    public NoteRequiredException(String message) {
        super(message);
    }
}
