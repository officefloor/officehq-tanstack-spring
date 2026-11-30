package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A reopen refused: only a steward may reopen a closed period. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PeriodReopenRefusedException extends RuntimeException {

    public PeriodReopenRefusedException(String message) {
        super(message);
    }
}
