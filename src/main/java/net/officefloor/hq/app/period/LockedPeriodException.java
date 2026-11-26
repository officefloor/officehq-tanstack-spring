package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change refused because of the period's lock: reopening a locked period, or locking a locked one (or unlocking an unlocked one). */
@ResponseStatus(HttpStatus.CONFLICT)
public class LockedPeriodException extends RuntimeException {
    public LockedPeriodException(String message) {
        super(message);
    }
}
