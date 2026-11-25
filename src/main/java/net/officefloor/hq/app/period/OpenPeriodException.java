package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Reopening a period that is not closed is refused. */
@ResponseStatus(HttpStatus.CONFLICT)
public class OpenPeriodException extends RuntimeException {
    public OpenPeriodException(String message) {
        super(message);
    }
}
