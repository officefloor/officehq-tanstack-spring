package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be given a due-by directly: it is not DRAFT, OPEN or PENDING, or the user is not a steward. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimDueBySetException extends RuntimeException {
    public ClaimDueBySetException(String message) {
        super(message);
    }
}
