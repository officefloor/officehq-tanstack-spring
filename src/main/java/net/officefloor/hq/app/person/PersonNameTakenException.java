package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Another person on the sheet already has this name. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonNameTakenException extends RuntimeException {
    public PersonNameTakenException(String sheet, String name) {
        super("The name " + name + " is already in use on sheet " + sheet);
    }
}
