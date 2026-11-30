package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A negative amount (a correction) that does not name a SETTLED claim of the same person, or a
 *  corrected number given with an amount that is not negative. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidCorrectionException extends RuntimeException {

    public InvalidCorrectionException(String message) {
        super(message);
    }
}
