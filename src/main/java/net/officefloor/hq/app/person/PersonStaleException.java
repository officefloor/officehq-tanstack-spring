package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The person was saved by someone else since the editor loaded it. */
@ResponseStatus(HttpStatus.PRECONDITION_FAILED)
public class PersonStaleException extends RuntimeException {
    public PersonStaleException(String sheet, Long id) {
        super("Person " + id + " on sheet " + sheet + " was changed since it was loaded");
    }
}
