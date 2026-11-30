package net.officefloor.hq.app.plan;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A plan that cannot be added: a bad amount, interval or date, or an end before its start. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidPlanException extends RuntimeException {

    public InvalidPlanException(String message) {
        super(message);
    }
}
