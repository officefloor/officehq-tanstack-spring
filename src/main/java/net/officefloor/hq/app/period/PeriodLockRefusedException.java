package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A lock or unlock refused: only a steward may lock or unlock a period. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PeriodLockRefusedException extends RuntimeException {

    public PeriodLockRefusedException(String message) {
        super(message);
    }
}
