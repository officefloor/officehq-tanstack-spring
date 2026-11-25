package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An open refused: the person already has as many open claims in the claim's period as it caps. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimCapException extends RuntimeException {
    public ClaimCapException(String message) {
        super(message);
    }
}
