package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim's status does not allow this change. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimStatusException extends RuntimeException {
    public ClaimStatusException(Long id, ClaimStatus from, ClaimStatus to) {
        super("Claim " + id + " cannot go from " + from + " to " + to);
    }
}
