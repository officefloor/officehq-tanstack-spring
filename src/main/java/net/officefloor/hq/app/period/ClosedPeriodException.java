package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change refused because it touches a closed period: closing it again, or a claim dated inside it. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClosedPeriodException extends RuntimeException {
    public ClosedPeriodException(String message) {
        super(message);
    }
}
