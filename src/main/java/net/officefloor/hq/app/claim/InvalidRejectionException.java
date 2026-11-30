package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A rejection of a PENDING claim given without a reason. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidRejectionException extends RuntimeException {

    public InvalidRejectionException(String message) {
        super(message);
    }
}
