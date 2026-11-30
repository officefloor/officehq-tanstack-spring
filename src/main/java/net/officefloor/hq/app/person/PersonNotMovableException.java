package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A move that may not be made: the top person up, or the bottom person down. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonNotMovableException extends RuntimeException {

    public PersonNotMovableException(String message) {
        super(message);
    }
}
