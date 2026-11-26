package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pasted opening line that cannot be read as name,period,amount, or names no one or no period on the sheet. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class BadOpeningException extends RuntimeException {
    public BadOpeningException(String message) {
        super(message);
    }
}
