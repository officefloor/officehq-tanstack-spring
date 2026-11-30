package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An opening of a claim due above the note threshold that has an empty note. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class NoteRequiredException extends RuntimeException {

    public NoteRequiredException(Long id) {
        super("Claim " + id + " is due above the note threshold and has no note");
    }
}
