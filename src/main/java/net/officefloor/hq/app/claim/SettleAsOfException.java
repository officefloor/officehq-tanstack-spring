package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim that cannot be settled as of a date: the date is after the sheet's today, or the claim did not exist then. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SettleAsOfException extends RuntimeException {
    public SettleAsOfException(String message) {
        super(message);
    }
}
