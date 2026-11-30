package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A period refused: its name is already used on the sheet, its to-date is before its from-date,
 *  or its dates overlap another period's. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidPeriodException extends RuntimeException {

    public InvalidPeriodException(String message) {
        super(message);
    }
}
