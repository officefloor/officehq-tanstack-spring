package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A fiscal year start month that is not a month (1 to 12). */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidFiscalStartMonthException extends RuntimeException {

    public InvalidFiscalStartMonthException(int month) {
        super("No month " + month + ": the fiscal year start month is 1 to 12");
    }
}
