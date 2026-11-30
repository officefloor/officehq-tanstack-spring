package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A reassignment the claim does not allow: a SETTLED or VOID claim cannot move, nor can a claim
 *  move to the person it already belongs to. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimNotMovableException extends RuntimeException {

    public ClaimNotMovableException(String message) {
        super(message);
    }
}
