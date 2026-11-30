package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A hold that may not be taken: one whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidHoldException extends RuntimeException {

    public InvalidHoldException(String message) {
        super(message);
    }
}
