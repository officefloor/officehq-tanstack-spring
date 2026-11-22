package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A delegation refused: made by anyone but a steward, or with a to-date before its from-date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DelegationRefusedException extends RuntimeException {
    public DelegationRefusedException(String message) {
        super(message);
    }
}
