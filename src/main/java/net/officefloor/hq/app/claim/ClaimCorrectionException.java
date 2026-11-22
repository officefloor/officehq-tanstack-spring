package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A negative amount that does not name a settled claim of the same person, or a number named by a claim that is not negative. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimCorrectionException extends RuntimeException {
    public ClaimCorrectionException(String message) {
        super(message);
    }
}
