package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An alias that cannot be added: blank, or equal (as names are compared) to a name or alias on the sheet. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class InvalidAliasException extends RuntimeException {

    public InvalidAliasException(String message) {
        super(message);
    }
}
