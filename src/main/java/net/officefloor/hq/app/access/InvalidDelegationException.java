package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A delegation refused: no user, or a to-date before the from-date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidDelegationException extends RuntimeException {

    public InvalidDelegationException(String message) {
        super(message);
    }
}
