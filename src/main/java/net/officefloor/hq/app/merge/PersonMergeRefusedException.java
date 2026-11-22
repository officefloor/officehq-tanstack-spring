package net.officefloor.hq.app.merge;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A merge that may not be made: by anyone but a steward, into the same person, or with either retired. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonMergeRefusedException extends RuntimeException {
    public PersonMergeRefusedException(String message) {
        super(message);
    }
}
