package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A period refused: its name is taken, its dates are the wrong way round, or it overlaps another. */
@ResponseStatus(HttpStatus.CONFLICT)
public class BadPeriodException extends RuntimeException {
    public BadPeriodException(String message) {
        super(message);
    }
}
