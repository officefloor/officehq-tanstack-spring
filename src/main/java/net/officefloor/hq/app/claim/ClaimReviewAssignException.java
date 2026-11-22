package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim's review cannot be assigned: the user is not a steward, the claim is not in REVIEW, or the user assigned is blank. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimReviewAssignException extends RuntimeException {
    public ClaimReviewAssignException(String message) {
        super(message);
    }
}
