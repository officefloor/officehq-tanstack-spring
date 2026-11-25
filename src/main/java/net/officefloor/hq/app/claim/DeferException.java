package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim that cannot be deferred (not OPEN, or a date not after the sheet's today), or one that cannot be settled while deferred. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DeferException extends RuntimeException {
    public DeferException(String message) {
        super(message);
    }
}
