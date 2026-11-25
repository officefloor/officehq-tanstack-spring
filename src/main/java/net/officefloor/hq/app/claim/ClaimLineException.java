package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A line refused (an empty label, a quantity below 1), or an edit typing an amount other than its lines'. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ClaimLineException extends RuntimeException {
    public ClaimLineException(String message) {
        super(message);
    }
}
