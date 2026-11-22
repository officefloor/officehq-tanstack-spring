package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Only a steward re-settles a claim, and only a SETTLED one. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClaimResettleException extends RuntimeException {
    public ClaimResettleException(String message) {
        super(message);
    }
}
