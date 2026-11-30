package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim settled as of a date after the sheet's today, or one on which the claim did not yet exist. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidSettleDateException extends RuntimeException {

    public InvalidSettleDateException(String message) {
        super(message);
    }
}
