package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A setting of a claim's due-by by someone who may not make it: only a steward may. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class DueBySetRefusedException extends RuntimeException {

    public DueBySetRefusedException(String message) {
        super(message);
    }
}
