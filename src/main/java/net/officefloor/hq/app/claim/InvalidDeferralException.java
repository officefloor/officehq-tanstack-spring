package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A deferral refused: the claim is not OPEN, or the date is not after the sheet's today. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidDeferralException extends RuntimeException {

    public InvalidDeferralException(String message) {
        super(message);
    }
}
