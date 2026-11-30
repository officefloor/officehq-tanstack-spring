package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A re-date of a claim by someone who may not make it: only a steward may. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class RedateRefusedException extends RuntimeException {

    public RedateRefusedException(String message) {
        super(message);
    }
}
