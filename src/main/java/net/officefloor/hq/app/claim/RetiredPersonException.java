package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim dated after its person's retirement date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RetiredPersonException extends RuntimeException {
    public RetiredPersonException(String message) {
        super(message);
    }
}
