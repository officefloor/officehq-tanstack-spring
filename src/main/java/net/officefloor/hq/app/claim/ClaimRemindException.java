package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim cannot be reminded: it is not OPEN or PENDING, or it was already reminded on the sheet's today. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimRemindException extends RuntimeException {
    public ClaimRemindException(String message) {
        super(message);
    }
}
