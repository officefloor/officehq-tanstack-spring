package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change refused because it touches a closed period: closing one already closed, or a claim
 *  dated inside a closed period. */
@ResponseStatus(HttpStatus.LOCKED)
public class PeriodClosedException extends RuntimeException {

    public PeriodClosedException(String message) {
        super(message);
    }
}
