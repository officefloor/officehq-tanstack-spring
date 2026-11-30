package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A flag that may not be set: one with a blank reason or no until date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidFlagException extends RuntimeException {

    public InvalidFlagException(String message) {
        super(message);
    }
}
