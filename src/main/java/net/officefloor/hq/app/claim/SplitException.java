package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim that cannot be split: not OPEN, deferred, or an amount not above 0.00 and below the claim's. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SplitException extends RuntimeException {
    public SplitException(String message) {
        super(message);
    }
}
