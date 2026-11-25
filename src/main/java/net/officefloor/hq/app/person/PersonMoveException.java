package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A move past the end of the list: the top person up, or the bottom person down. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonMoveException extends RuntimeException {
    public PersonMoveException(String message) {
        super(message);
    }
}
