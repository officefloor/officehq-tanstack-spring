package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A transfer that may not be made: of a retired person, or to the sheet the person is already on. */
@ResponseStatus(HttpStatus.CONFLICT)
public class BadTransferException extends RuntimeException {
    public BadTransferException(String message) {
        super(message);
    }
}
