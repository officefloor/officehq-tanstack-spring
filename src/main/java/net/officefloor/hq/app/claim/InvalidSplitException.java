package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A split refused: the claim is not an OPEN claim (or is deferred), or the amount is not more than
 *  0.00 and less than the claim's amount. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidSplitException extends RuntimeException {

    public InvalidSplitException(String message) {
        super(message);
    }
}
