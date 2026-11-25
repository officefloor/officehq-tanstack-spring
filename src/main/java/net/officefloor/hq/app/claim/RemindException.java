package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A reminder that cannot be written: the claim is not OPEN or PENDING, or was already reminded on the sheet's today. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RemindException extends RuntimeException {
    public RemindException(String message) {
        super(message);
    }
}
