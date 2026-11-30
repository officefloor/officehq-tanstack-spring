package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim line refused: no label, a quantity not a whole number of at least 1, or a unit amount not
 *  a number with up to two decimals. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidClaimLineException extends RuntimeException {

    public InvalidClaimLineException(String message) {
        super(message);
    }
}
