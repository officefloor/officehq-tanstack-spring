package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be split: it is not OPEN (or is deferred), or the amount is not more than 0.00
 *  and less than the claim's amount. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimSplitException extends RuntimeException {
    public ClaimSplitException(String message) {
        super(message);
    }
}
