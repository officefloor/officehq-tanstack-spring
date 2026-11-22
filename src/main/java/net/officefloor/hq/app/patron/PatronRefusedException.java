package net.officefloor.hq.app.patron;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A patron that may not be named: the person themselves, or one already named. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PatronRefusedException extends RuntimeException {
    public PatronRefusedException(String message) {
        super(message);
    }
}
