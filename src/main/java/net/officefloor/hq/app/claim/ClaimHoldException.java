package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be held or released: it is not OPEN or PENDING. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimHoldException extends RuntimeException {
    public ClaimHoldException(String message) {
        super(message);
    }
}
