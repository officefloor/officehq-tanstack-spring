package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A merge that may not be made: a person into themselves, or either of them retired. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidMergeException extends RuntimeException {

    public InvalidMergeException(String message) {
        super(message);
    }
}
