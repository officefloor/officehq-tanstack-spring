package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim that cannot be re-dated: not OPEN or PENDING, or the new date is after its person's retirement. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RedateException extends RuntimeException {
    public RedateException(String message) {
        super(message);
    }
}
