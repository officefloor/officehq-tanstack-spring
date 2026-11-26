package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A flag with a blank reason. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadFlagException extends RuntimeException {
    public BadFlagException(String message) {
        super(message);
    }
}
