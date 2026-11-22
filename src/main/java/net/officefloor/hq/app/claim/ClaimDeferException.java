package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be deferred (not OPEN, or the date is not after the sheet's today), or cannot be
 *  settled while it is deferred. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimDeferException extends RuntimeException {
    public ClaimDeferException(String message) {
        super(message);
    }
}
