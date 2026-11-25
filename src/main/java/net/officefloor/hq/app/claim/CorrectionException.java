package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A negative amount (a correction) that does not name, by number, a SETTLED claim of the same
 * person; or a claim that is not a correction naming one.
 */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class CorrectionException extends RuntimeException {
    public CorrectionException(String message) {
        super(message);
    }
}
