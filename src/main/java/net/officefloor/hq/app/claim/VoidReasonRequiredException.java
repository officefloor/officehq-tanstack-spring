package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A void given without a reason from the sheet's list, while the list is not empty (or with one not on it). */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class VoidReasonRequiredException extends RuntimeException {

    public VoidReasonRequiredException(Long claimId) {
        super("Claim " + claimId + " needs a void reason from the sheet's list");
    }
}
