package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Unretiring a person who is not retired. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonUnretireRefusedException extends RuntimeException {
    public PersonUnretireRefusedException(String name) {
        super(name + " is not retired");
    }
}
