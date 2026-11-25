package net.officefloor.hq.app.voidreason;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A void without a reason from the sheet's list while the list is not empty, or with one not on it. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class VoidReasonException extends RuntimeException {
    public VoidReasonException(String message) {
        super(message);
    }
}
