package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A review of a REVIEW claim by someone who may not make it: only a steward may. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ReviewRefusedException extends RuntimeException {

    public ReviewRefusedException(String message) {
        super(message);
    }
}
