package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A waiver refused: the claim is not OPEN or PENDING, or its late charge is already waived. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidWaiverException extends RuntimeException {

    public InvalidWaiverException(String message) {
        super(message);
    }
}
