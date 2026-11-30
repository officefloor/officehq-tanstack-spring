package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A re-date refused: the claim is not OPEN or PENDING. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidRedateException extends RuntimeException {

    public InvalidRedateException(String message) {
        super(message);
    }
}
