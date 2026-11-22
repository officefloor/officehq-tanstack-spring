package net.officefloor.hq.app.voidreason;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A void reason that may not be added (blank or already listed), or a void whose reason is missing or not listed. */
@ResponseStatus(HttpStatus.CONFLICT)
public class VoidReasonRefusedException extends RuntimeException {
    public VoidReasonRefusedException(String message) {
        super(message);
    }
}
