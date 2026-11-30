package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A waiver of a claim's late charge by someone who may not make it: only a steward may. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class WaiveRefusedException extends RuntimeException {

    public WaiveRefusedException(String message) {
        super(message);
    }
}
