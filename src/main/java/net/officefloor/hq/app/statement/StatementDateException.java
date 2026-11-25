package net.officefloor.hq.app.statement;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A statement as of a date it cannot be taken as of: after the sheet's today, or before the person was on it. */
@ResponseStatus(HttpStatus.CONFLICT)
public class StatementDateException extends RuntimeException {

    public StatementDateException(String message) {
        super(message);
    }
}
