package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A reminder refused: the claim is not OPEN or PENDING, or it was already reminded on the sheet's today. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidReminderException extends RuntimeException {

    public InvalidReminderException(String message) {
        super(message);
    }
}
