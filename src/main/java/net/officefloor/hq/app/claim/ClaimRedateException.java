package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be re-dated: it is not OPEN or PENDING, or the user is not a steward. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimRedateException extends RuntimeException {
    public ClaimRedateException(String message) {
        super(message);
    }
}
