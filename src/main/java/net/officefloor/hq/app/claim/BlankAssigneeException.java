package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A review assigned to a blank user. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class BlankAssigneeException extends RuntimeException {
    public BlankAssigneeException(String message) {
        super(message);
    }
}
