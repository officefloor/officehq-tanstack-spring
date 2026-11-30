package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A clone of a sheet to an id that is blank or already used: refused, writing nothing. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidCloneException extends RuntimeException {

    public InvalidCloneException(String message) {
        super(message);
    }
}
