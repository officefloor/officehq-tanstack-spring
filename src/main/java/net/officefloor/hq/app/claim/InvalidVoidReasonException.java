package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A void reason that cannot go on the sheet's list: blank, or already on it. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidVoidReasonException extends RuntimeException {

    public InvalidVoidReasonException(String message) {
        super(message);
    }
}
