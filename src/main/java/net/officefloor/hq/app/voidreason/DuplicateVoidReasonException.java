package net.officefloor.hq.app.voidreason;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A void reason already on the sheet's list. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateVoidReasonException extends RuntimeException {
    public DuplicateVoidReasonException(String message) {
        super(message);
    }
}
