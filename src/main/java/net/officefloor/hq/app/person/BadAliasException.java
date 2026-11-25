package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A blank alias. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadAliasException extends RuntimeException {
    public BadAliasException(String message) {
        super(message);
    }
}
