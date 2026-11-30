package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim hold or release refused: the claim is not OPEN or PENDING. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidClaimHoldException extends RuntimeException {

    public InvalidClaimHoldException(String message) {
        super(message);
    }
}
