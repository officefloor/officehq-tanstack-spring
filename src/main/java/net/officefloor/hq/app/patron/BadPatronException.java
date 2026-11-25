package net.officefloor.hq.app.patron;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A patron that may not be named: the person themselves, or someone already their patron. */
@ResponseStatus(HttpStatus.CONFLICT)
public class BadPatronException extends RuntimeException {
    public BadPatronException(String message) {
        super(message);
    }
}
