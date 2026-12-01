package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A setting of a claim's due-by refused: the claim is not DRAFT, OPEN or PENDING. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidDueBySetException extends RuntimeException {

    public InvalidDueBySetException(String message) {
        super(message);
    }
}
