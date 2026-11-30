package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A patron the person may not name: themselves, or someone already their patron. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidPatronException extends RuntimeException {

    public InvalidPatronException(String message) {
        super(message);
    }
}
