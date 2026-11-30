package net.officefloor.hq.app.statement;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A statement asked for as of a date after the sheet's today, or one before the person was on the sheet. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidStatementDateException extends RuntimeException {

    public InvalidStatementDateException(String message) {
        super(message);
    }
}
