package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change only a steward may make, refused for anyone else. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class NotStewardException extends RuntimeException {
    public NotStewardException(String message) {
        super(message);
    }
}
