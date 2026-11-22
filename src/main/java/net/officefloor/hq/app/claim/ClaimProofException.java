package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A proof cannot be added to the claim (SETTLED, VOID or in a closed period), or the claim cannot be
 *  settled or approved because its due is above the proof threshold and it has no proof. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimProofException extends RuntimeException {
    public ClaimProofException(String message) {
        super(message);
    }
}
