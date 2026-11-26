package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A late charge that cannot be waived: the claim is not OPEN or PENDING, or is already waived. */
@ResponseStatus(HttpStatus.CONFLICT)
public class WaiveException extends RuntimeException {
    public WaiveException(String message) {
        super(message);
    }
}
