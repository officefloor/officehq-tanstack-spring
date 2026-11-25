package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A hold whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadHoldException extends RuntimeException {
    public BadHoldException(String message) {
        super(message);
    }
}
