package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A share refused: the claim is SETTLED, VOID or DELETED. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimNotShareableException extends RuntimeException {

    public ClaimNotShareableException(String message) {
        super(message);
    }
}
