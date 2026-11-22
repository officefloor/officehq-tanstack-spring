package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Another user holds the claim's editor open. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimLockedException extends RuntimeException {
    public ClaimLockedException(Long id, String holder) {
        super("Claim " + id + " is being edited by " + holder);
    }
}
