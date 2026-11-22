package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim's late charge cannot be waived: the user is not a steward, the claim is not OPEN or PENDING, or it is already waived. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimWaiveException extends RuntimeException {
    public ClaimWaiveException(String message) {
        super(message);
    }
}
