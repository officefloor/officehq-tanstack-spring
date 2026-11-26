package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim whose due-by cannot be set: not DRAFT, OPEN or PENDING. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DueBySetException extends RuntimeException {
    public DueBySetException(String message) {
        super(message);
    }
}
