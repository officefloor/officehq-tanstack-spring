package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim that cannot move to another person: settled or voided, or the target is not another person on the sheet. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ReassignException extends RuntimeException {
    public ReassignException(String message) {
        super(message);
    }
}
