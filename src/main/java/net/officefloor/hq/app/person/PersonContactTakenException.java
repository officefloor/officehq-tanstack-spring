package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Another person on the sheet already has this contact. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonContactTakenException extends RuntimeException {
    public PersonContactTakenException(String sheet, String contact) {
        super("The contact " + contact + " is already in use on sheet " + sheet);
    }
}
