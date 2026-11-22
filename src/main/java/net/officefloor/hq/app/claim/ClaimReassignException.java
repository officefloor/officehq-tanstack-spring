package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Only a steward moves a claim, and only to another person on the sheet. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClaimReassignException extends RuntimeException {
    public ClaimReassignException(String message) {
        super(message);
    }
}
