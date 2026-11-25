package net.officefloor.hq.app.plan;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A plan that may not be added: its end is before its start. */
@ResponseStatus(HttpStatus.CONFLICT)
public class BadPlanException extends RuntimeException {
    public BadPlanException(String message) {
        super(message);
    }
}
