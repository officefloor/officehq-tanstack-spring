package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A reassignment by someone who may not make it: only a steward moves a claim to another person. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ReassignRefusedException extends RuntimeException {

    public ReassignRefusedException(String message) {
        super(message);
    }
}
