package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A re-settle of a SETTLED claim by someone who may not make it: only a steward may. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ResettleRefusedException extends RuntimeException {

    public ResettleRefusedException(String message) {
        super(message);
    }
}
