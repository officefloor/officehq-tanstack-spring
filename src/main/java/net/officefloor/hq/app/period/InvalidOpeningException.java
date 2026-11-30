package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pasted opening balance that is not name,period,amount for a person and a period on the sheet. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidOpeningException extends RuntimeException {
    public InvalidOpeningException(String message) {
        super(message);
    }
}
