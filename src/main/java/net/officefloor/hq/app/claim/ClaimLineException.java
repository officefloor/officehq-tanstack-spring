package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The line cannot be added (no label, a quantity below 1, a unit amount not of two decimals), or the
 *  claim's amount cannot be typed over its lines. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ClaimLineException extends RuntimeException {
    public ClaimLineException(String message) {
        super(message);
    }
}
