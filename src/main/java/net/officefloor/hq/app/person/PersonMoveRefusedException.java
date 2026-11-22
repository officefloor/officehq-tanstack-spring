package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A move past the top or the bottom of the list. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonMoveRefusedException extends RuntimeException {
    public PersonMoveRefusedException(String message) {
        super(message);
    }
}
