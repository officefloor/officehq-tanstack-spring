package net.officefloor.hq.app.statement;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A statement cancelled for a person who has none. */
@ResponseStatus(HttpStatus.CONFLICT)
public class NoStatementException extends RuntimeException {

    public NoStatementException(String message) {
        super(message);
    }
}
