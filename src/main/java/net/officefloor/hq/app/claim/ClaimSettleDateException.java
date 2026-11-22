package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be settled as of the date: it is after the sheet's today, or the claim did not exist then. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimSettleDateException extends RuntimeException {
    public ClaimSettleDateException(String message) {
        super(message);
    }
}
