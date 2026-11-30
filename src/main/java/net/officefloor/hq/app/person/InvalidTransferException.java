package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A transfer that may not be made: to the sheet itself, of a retired person, or clashing with a
 *  name, alias or contact already on the other sheet. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidTransferException extends RuntimeException {

    public InvalidTransferException(String message) {
        super(message);
    }
}
